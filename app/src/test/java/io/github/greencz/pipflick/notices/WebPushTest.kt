package io.github.greencz.pipflick.notices

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPrivateKeySpec

/** The example of RFC 8291, appendix A. */
class WebPushTest : FunSpec({
    val message = WebPush.toBytes(
        "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPT" +
            "pK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN",
    )
    val publicPoint = WebPush.toBytes("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4")
    val secret = WebPush.toBytes("BTBZMqHH6r4Tts7J_aSIgg")
    val privateKey = run {
        val curve = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val number = BigInteger(1, WebPush.toBytes("q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94"))
        KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(number, curve)).encoded
    }

    test("opens the example of the standard") {
        WebPush.open(message, privateKey, publicPoint, secret) shouldBe "When I grow up, I want to be a watermelon"
    }

    test("refuses a message that was changed, cut short or meant for somebody else") {
        val changed = message.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        shouldThrow<GeneralSecurityException> { WebPush.open(changed, privateKey, publicPoint, secret) }
        shouldThrow<GeneralSecurityException> { WebPush.open(message.copyOf(60), privateKey, publicPoint, secret) }
        shouldThrow<GeneralSecurityException> { WebPush.open(message, privateKey, publicPoint, ByteArray(16)) }
    }

    test("writes a public key as 65 bytes, also when a number is short") {
        repeat(300) {
            val point = WebPush.toPoint(WebPush.makeKeys().public as ECPublicKey)
            point.size shouldBe 65
            point[0] shouldBe 4.toByte()
        }
    }
})
