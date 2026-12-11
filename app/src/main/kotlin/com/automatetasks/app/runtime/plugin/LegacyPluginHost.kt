package com.automatetasks.app.runtime.plugin

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.automatetasks.app.core.variable.ScopedVariableEngine
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class LegacyPluginKind {
    ACTION_SETTING,
    CONDITION,
    TASKER_EVENT,
}

data class DiscoveredPlugin(
    val kind: LegacyPluginKind,
    val packageName: String,
    val activityClassName: String,
    val label: String,
)

/**
 * Layer 1 host bridge for legacy Locale (`com.twofortyfouram.locale`) and Tasker
 * (`net.dinglisch.android.tasker`) plugins, plus HMAC-SHA256 payload signing.
 */
object LegacyPluginHost {

    const val ACTION_EDIT_SETTING = "com.twofortyfouram.locale.intent.action.EDIT_SETTING"
    const val ACTION_FIRE_SETTING = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
    const val ACTION_EDIT_CONDITION = "com.twofortyfouram.locale.intent.action.EDIT_CONDITION"
    const val ACTION_QUERY_CONDITION = "com.twofortyfouram.locale.intent.action.QUERY_CONDITION"
    const val ACTION_EDIT_EVENT = "net.dinglisch.android.tasker.ACTION_EDIT_EVENT"
    const val ACTION_REQUEST_QUERY = "com.twofortyfouram.locale.intent.action.REQUEST_QUERY"

    const val EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val EXTRA_STRING_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"
    const val EXTRA_VARIABLE_REPLACE_KEYS = "net.dinglisch.android.tasker.extras.VARIABLE_REPLACE_KEYS"

    const val MAX_BUNDLE_BYTES = 25 * 1024

    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val AES_GCM_IV_BYTES = 12
    private const val AES_GCM_TAG_BITS = 128
    private const val HEX_DIGITS = "0123456789abcdef"

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun scanInstalledPlugins(context: Context): List<DiscoveredPlugin> {
        val pm = context.packageManager
        val discovered = LinkedHashMap<Triple<LegacyPluginKind, String, String>, DiscoveredPlugin>()

        val actionKinds = listOf(
            ACTION_EDIT_SETTING to LegacyPluginKind.ACTION_SETTING,
            ACTION_EDIT_CONDITION to LegacyPluginKind.CONDITION,
            ACTION_EDIT_EVENT to LegacyPluginKind.TASKER_EVENT,
        )

        for ((action, kind) in actionKinds) {
            val matches = queryIntentActivitiesCompat(pm, Intent(action))
            for (info in matches) {
                val activityInfo = info.activityInfo ?: continue
                val packageName = activityInfo.packageName ?: continue
                val className = activityInfo.name ?: continue
                val label = info.loadLabel(pm).toString().trim().takeUnless { it.isEmpty() }
                    ?: className
                val key = Triple(kind, packageName, className)
                discovered.putIfAbsent(
                    key,
                    DiscoveredPlugin(
                        kind = kind,
                        packageName = packageName,
                        activityClassName = className,
                        label = label,
                    ),
                )
            }
        }

        return discovered.values.toList()
    }

    fun validatePluginEditResult(
        resultCode: Int,
        data: Intent?,
    ): Result<Pair<Bundle, String>> {
        if (resultCode != Activity.RESULT_OK) {
            return Result.failure(
                IllegalStateException("Plugin edit did not succeed (resultCode=$resultCode)"),
            )
        }
        if (data == null) {
            return Result.failure(IllegalArgumentException("Plugin edit returned null Intent"))
        }

        val blurb = data.getStringExtra(EXTRA_STRING_BLURB)
            ?: return Result.failure(
                IllegalArgumentException("Plugin edit result missing $EXTRA_STRING_BLURB"),
            )

        val bundle = data.getBundleExtra(EXTRA_BUNDLE)
            ?: return Result.failure(
                IllegalArgumentException("Plugin edit result missing $EXTRA_BUNDLE"),
            )

        val serializedBytes = measureBundleParcelBytes(bundle)
        if (serializedBytes > MAX_BUNDLE_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "Plugin bundle exceeds max size ($serializedBytes > $MAX_BUNDLE_BYTES bytes)",
                ),
            )
        }

        return Result.success(Bundle(bundle) to blurb)
    }

    fun interpolateVariablesInBundle(
        bundle: Bundle,
        variableEngine: ScopedVariableEngine,
        ruleId: String? = null,
    ): Bundle {
        val copy = Bundle(bundle)
        val rawReplaceKeys = copy.getString(EXTRA_VARIABLE_REPLACE_KEYS)
        if (rawReplaceKeys.isNullOrBlank()) return copy

        val keys = rawReplaceKeys.trim().split(WHITESPACE_REGEX)
        for (key in keys) {
            if (key.isEmpty()) continue
            val currentValue = copy.getString(key) ?: continue
            val interpolated = variableEngine.interpolate(currentValue, ruleId = ruleId)
            copy.putString(key, interpolated)
        }
        return copy
    }

    fun firePluginSetting(
        context: Context,
        packageName: String,
        storedBundle: Bundle,
        variableEngine: ScopedVariableEngine,
        ruleId: String? = null,
    ): Boolean {
        if (packageName.isBlank()) return false

        val interpolatedBundle = interpolateVariablesInBundle(storedBundle, variableEngine, ruleId)
        val pm = context.packageManager

        val serviceQueryIntent = Intent(ACTION_FIRE_SETTING).apply {
            `package` = packageName
        }
        val services = queryIntentServicesCompat(pm, serviceQueryIntent)
        if (services.isNotEmpty()) {
            var startedAnyService = false
            for (resolveInfo in services) {
                val serviceInfo = resolveInfo.serviceInfo ?: continue
                val serviceIntent = Intent(ACTION_FIRE_SETTING).apply {
                    component = ComponentName(serviceInfo.packageName, serviceInfo.name)
                    putExtra(EXTRA_BUNDLE, interpolatedBundle)
                }
                try {
                    if (context.startService(serviceIntent) != null) {
                        startedAnyService = true
                    }
                } catch (_: IllegalStateException) {
                    // Background start restricted on Android 8+; fall back to explicit broadcast below.
                } catch (_: SecurityException) {
                    // Unexported or permission-gated service; fall back to explicit broadcast below.
                }
            }
            if (startedAnyService) return true
        }

        val broadcastQueryIntent = Intent(ACTION_FIRE_SETTING).apply {
            `package` = packageName
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        val receivers = queryBroadcastReceiversCompat(pm, broadcastQueryIntent)

        return try {
            if (receivers.isNotEmpty()) {
                var sentAny = false
                for (resolveInfo in receivers) {
                    val receiverInfo = resolveInfo.activityInfo ?: continue
                    val explicitBroadcast = Intent(ACTION_FIRE_SETTING).apply {
                        `package` = receiverInfo.packageName
                        component = ComponentName(receiverInfo.packageName, receiverInfo.name)
                        putExtra(EXTRA_BUNDLE, interpolatedBundle)
                        addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                    }
                    context.sendBroadcast(explicitBroadcast)
                    sentAny = true
                }
                sentAny
            } else {
                val explicitPackageBroadcast = Intent(ACTION_FIRE_SETTING).apply {
                    `package` = packageName
                    putExtra(EXTRA_BUNDLE, interpolatedBundle)
                    addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                }
                context.sendBroadcast(explicitPackageBroadcast)
                true
            }
        } catch (_: SecurityException) {
            false
        }
    }

    fun signPayloadHmacSha256(payload: String, secretBytes: ByteArray): String {
        require(secretBytes.isNotEmpty()) { "HMAC secret must not be empty" }
        val digest = computeHmacSha256Bytes(payload, secretBytes)
        return encodeHex(digest)
    }

    fun verifyPayloadHmacSha256(
        payload: String,
        signatureHex: String,
        secretBytes: ByteArray,
    ): Boolean {
        if (secretBytes.isEmpty()) return false
        val providedBytes = decodeHexOrNull(signatureHex) ?: return false
        val expectedBytes = computeHmacSha256Bytes(payload, secretBytes)
        return MessageDigest.isEqual(expectedBytes, providedBytes)
    }

    /**
     * Optional on-device helper that wraps an HMAC secret using an AES-256-GCM key
     * stored in AndroidKeyStore. Format: `[12-byte IV || ciphertext+tag]`.
     */
    fun wrapSecretWithAndroidKeyStore(keyAlias: String, secretBytes: ByteArray): ByteArray {
        require(keyAlias.isNotBlank()) { "Key alias must not be blank" }
        require(secretBytes.isNotEmpty()) { "Secret must not be empty" }
        val key = getOrCreateAndroidKeyStoreAesKey(keyAlias)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(secretBytes)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    /**
     * Unwraps an HMAC secret previously protected with [wrapSecretWithAndroidKeyStore].
     */
    fun unwrapSecretWithAndroidKeyStore(keyAlias: String, wrappedSecret: ByteArray): ByteArray {
        require(keyAlias.isNotBlank()) { "Key alias must not be blank" }
        require(wrappedSecret.size > AES_GCM_IV_BYTES) { "Wrapped secret is truncated" }
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        val key = keyStore.getKey(keyAlias, null) as? SecretKey
            ?: throw IllegalStateException("AndroidKeyStore key '$keyAlias' not found")
        val iv = wrappedSecret.copyOfRange(0, AES_GCM_IV_BYTES)
        val ciphertext = wrappedSecret.copyOfRange(AES_GCM_IV_BYTES, wrappedSecret.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(AES_GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateAndroidKeyStoreAesKey(keyAlias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE_PROVIDER,
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun measureBundleParcelBytes(bundle: Bundle): Int {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(bundle)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    private fun queryIntentActivitiesCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

    private fun queryIntentServicesCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }

    private fun queryBroadcastReceiversCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryBroadcastReceivers(intent, 0)
        }

    private fun computeHmacSha256Bytes(payload: String, secretBytes: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(secretBytes, HMAC_ALGORITHM))
        return mac.doFinal(payload.toByteArray(Charsets.UTF_8))
    }

    private fun encodeHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_DIGITS[v ushr 4]
            chars[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
        }
        return String(chars)
    }

    private fun decodeHexOrNull(hex: String): ByteArray? {
        if (hex.isEmpty() || (hex.length and 1) != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val high = hexNibble(hex[i * 2])
            val low = hexNibble(hex[i * 2 + 1])
            if (high < 0 || low < 0) return null
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private fun hexNibble(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }
}
