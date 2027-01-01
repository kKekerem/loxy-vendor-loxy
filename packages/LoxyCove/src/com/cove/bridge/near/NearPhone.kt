package com.cove.bridge.near

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import org.json.JSONArray
import org.json.JSONObject

/** This phone for the others. Its key is made in the phone's secure hardware and cannot be read out of it. */
class NearPhone private constructor(private val context: Context) : NearSelf {
    private val prefs = context.getSharedPreferences("cove_near", Context.MODE_PRIVATE)
    private val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    /** The name the user gave the phone in Settings > About. */
    override val name: String
        get() = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim()?.ifEmpty { null } ?: Build.MODEL

    override val publicKey: ByteArray by lazy {
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).run {
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build()
                )
                generateKeyPair()
            }
        }
        store.getCertificate(ALIAS).publicKey.encoded
    }

    override val sight: ByteArray by lazy {
        prefs.getString(SIGHT, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: NearCrypto.bytes(32).also {
            prefs.edit().putString(SIGHT, Base64.encodeToString(it, Base64.NO_WRAP)).apply()
        }
    }

    override fun sign(data: ByteArray): ByteArray {
        publicKey
        return Signature.getInstance("SHA256withECDSA").run {
            initSign(store.getKey(ALIAS, null) as PrivateKey)
            update(data)
            sign()
        }
    }

    @get:Synchronized
    val friends: List<NearKnown>
        get() = runCatching {
            val list = JSONArray(prefs.getString(FRIENDS, "[]"))
            List(list.length()) {
                val o = list.getJSONObject(it)
                NearKnown(o.getString("id"), o.getString("name"), Base64.decode(o.getString("sight"), Base64.NO_WRAP))
            }
        }.getOrDefault(emptyList())

    override fun known(id: String): NearKnown? = friends.firstOrNull { it.id == id }

    @Synchronized
    override fun remember(device: NearKnown) = write(friends.filter { it.id != device.id } + device)

    @Synchronized
    fun forget(id: String) = write(friends.filter { it.id != id })

    private fun write(all: List<NearKnown>) {
        val list = JSONArray()
        for (f in all) {
            list.put(
                JSONObject().put("id", f.id).put("name", f.name).put("sight", Base64.encodeToString(f.sight, Base64.NO_WRAP))
            )
        }
        prefs.edit().putString(FRIENDS, list.toString()).apply()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "cove-near"
        private const val SIGHT = "sight"
        private const val FRIENDS = "friends"
        @Volatile
        private var one: NearPhone? = null

        fun of(context: Context): NearPhone =
            one ?: synchronized(this) { one ?: NearPhone(context.applicationContext).also { one = it } }
    }
}
