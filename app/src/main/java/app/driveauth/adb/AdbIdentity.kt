// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.adb

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.flyfishxu.kadb.cert.KadbPrivateKeyStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The ADB client key that the phone's wireless debugging trusts after pairing. Stored encrypted with a
 * non-exportable Android Keystore AES key, in no-backup storage.
 */
class AdbIdentity(context: Context) : KadbPrivateKeyStore {
    private val file = context.noBackupFilesDir.resolve("adb-identity.bin")

    fun exists() = file.exists()

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (keyStore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    @Synchronized
    override fun readPrivateKeyPem(): ByteArray? {
        if (!file.exists()) return null
        val data = file.readBytes()
        require(data.size > 13 && data[0] == VERSION) { "stored ADB identity is damaged" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data.copyOfRange(1, 13)))
        return cipher.doFinal(data.copyOfRange(13, data.size))
    }

    @Synchronized
    override fun writePrivateKeyPemAtomic(privateKeyPem: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val tmp = file.resolveSibling(file.name + ".tmp")
        tmp.outputStream().use {
            it.write(byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(privateKeyPem))
            it.fd.sync()
        }
        check(tmp.renameTo(file)) { "could not save the ADB identity" }
    }

    @Synchronized
    override fun clear() {
        file.delete()
        keyStore().deleteEntry(ALIAS)
    }

    private companion object {
        const val ALIAS = "driveauth.adb.identity"
        const val VERSION: Byte = 1
    }
}
