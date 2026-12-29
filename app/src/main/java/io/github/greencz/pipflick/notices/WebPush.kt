package io.github.greencz.pipflick.notices

import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

/** Opens a message a server sent the way it would send it to a browser (RFC 8291, aes128gcm). Whoever carries it cannot. */
@Suppress("MagicNumber")
object WebPush {
    private const val SALT_SIZE = 16
    private const val POINT_SIZE = 65
    private const val HEADER_SIZE = SALT_SIZE + 5
    private const val BODY_START = HEADER_SIZE + POINT_SIZE
    private const val TAG_SIZE = 16
    private const val FIELD_SIZE = 32
    private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

    fun makeKeys(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    fun toText(bytes: ByteArray): String = base64.encode(bytes)

    fun toBytes(text: String): ByteArray = base64.decode(text)

    /** The public key the way a browser hands it to a server. */
    fun toPoint(key: ECPublicKey): ByteArray = byteArrayOf(4) + toField(key.w.affineX) + toField(key.w.affineY)

    private fun toField(number: BigInteger): ByteArray {
        val raw = number.toByteArray()
        return ByteArray((FIELD_SIZE - raw.size).coerceAtLeast(0)) + raw.takeLast(FIELD_SIZE)
    }

    @Throws(GeneralSecurityException::class)
    fun open(message: ByteArray, privateKey: ByteArray, publicPoint: ByteArray, secret: ByteArray): String {
        if (message.size <= BODY_START + TAG_SIZE || message[HEADER_SIZE - 1].toInt() != POINT_SIZE) {
            throw GeneralSecurityException("This is not a message for a browser")
        }
        val salt = message.copyOf(SALT_SIZE)
        val senderPoint = message.copyOfRange(HEADER_SIZE, BODY_START)

        val shared = agree(privateKey, senderPoint)
        val input = hmac(hmac(secret, shared), "WebPush: info\u0000".toByteArray() + publicPoint + senderPoint + 1)
        val root = hmac(salt, input)
        val key = hmac(root, "Content-Encoding: aes128gcm\u0000".toByteArray() + 1).copyOf(16)
        val nonce = hmac(root, "Content-Encoding: nonce\u0000".toByteArray() + 1).copyOf(12)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
        val padded = cipher.doFinal(message, BODY_START, message.size - BODY_START)
        // The text, a 2, and zeros to hide how long it is
        val end = padded.indexOfLast { it.toInt() != 0 }
        if (end < 0 || padded[end].toInt() != 2) throw GeneralSecurityException("The message is not complete")
        return String(padded, 0, end, Charsets.UTF_8)
    }

    private fun agree(privateKey: ByteArray, point: ByteArray): ByteArray {
        val factory = KeyFactory.getInstance("EC")
        val mine = factory.generatePrivate(PKCS8EncodedKeySpec(privateKey)) as ECPrivateKey
        val place = ECPoint(
            BigInteger(1, point.copyOfRange(1, FIELD_SIZE + 1)),
            BigInteger(1, point.copyOfRange(FIELD_SIZE + 1, POINT_SIZE)),
        )
        return KeyAgreement.getInstance("ECDH").run {
            init(mine)
            doPhase(factory.generatePublic(ECPublicKeySpec(place, mine.params)), true)
            generateSecret()
        }
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(data)
    }
}
