package com.solagotchi

import com.funkatronics.encoders.Base58
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.security.MessageDigest
import org.bouncycastle.math.ec.rfc8032.Ed25519

internal class PaymentProblem(message: String) : Exception(message)
internal fun ensurePay(ok: Boolean, message: String) {
    if (!ok) throw PaymentProblem(message)
}

internal const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
internal const val SYSTEM_ID = "11111111111111111111111111111111"
internal const val TOKEN_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
internal const val ATA_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"

internal enum class Currency(val mint: String, val scale: Int) {
    SOL(com.solagotchi.SOL, 9), USDC(USDC_MINT, 6);
    fun format(units: Long) = BigDecimal.valueOf(units, scale).stripTrailingZeros().toPlainString()
    fun units(text: String): Long {
        ensurePay(text.length in 1..32 && Regex("[0-9]+(\\.[0-9]{1,$scale})?").matches(text),
            "Enter a positive amount with up to $scale decimal places.")
        val value = try { BigDecimal(text).movePointRight(scale).longValueExact() }
            catch (_: ArithmeticException) { throw PaymentProblem("Amount is too large.") }
        ensurePay(value > 0, "Enter an amount above zero.")
        return value
    }
}

internal data class PayTo(val recipient:String, val asset:Currency, val amount:Long?, val reference:String? = null) {
    fun uri() = buildString {
        append("solana:"); append(recipient)
        val params = mutableListOf<String>()
        amount?.let { params += "amount=" + asset.format(it) }
        if (asset != Currency.SOL) params += "spl-token=" + asset.mint
        reference?.let { params += "reference=$it" }
        if (params.isNotEmpty()) append(params.joinToString("&","?"))
    }
}

// Only a constrained transfer request. No remote transactions, URLs or arbitrary instructions.
internal object PayWire {
    private val base58 = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")
    fun key(address: String): ByteArray {
        ensurePay(base58.matches(address), "Enter a Solana address.")
        val bytes = Base58.decode(address)
        ensurePay(bytes.size == 32 && Base58.encodeToString(bytes) == address, "Invalid Solana address.")
        return bytes
    }

    fun wallet(address: String) {
        val bytes = key(address)
        ensurePay(address !in coinBook && Ed25519.validatePublicKeyFull(bytes, 0),
            "Use the recipient’s wallet address, not a token or program.")
    }

    fun read(input: String, default: Currency = Currency.SOL): PayTo {
        val text = input.trim()
        ensurePay(text.length in 1..768, "Enter a Solana address or payment QR.")
        val url = text.startsWith("solana:", ignoreCase = true)
        val body = if (url) text.substringAfter(':') else text
        val recipient = if (url) body.substringBefore('?') else body
        wallet(recipient)
        val params = mutableMapOf<String,String>()
        if (url && '?' in body) for (item in body.substringAfter('?').split('&')) {
            val field = item.substringBefore('=')
            val value = item.substringAfter('=', "")
            ensurePay(field in setOf("spl-token","amount","reference","label","message") &&
                value.isNotEmpty() && field !in params && '#' !in value,
                "Unsupported payment request. Ask for a simple transfer QR.")
            // Labels are untrusted display text, never identity or a destination.
            params[field] = value
        }
        val asset = when {
            !url -> default
            "spl-token" !in params -> Currency.SOL
            params["spl-token"] == USDC_MINT -> Currency.USDC
            else -> throw PaymentProblem("Only SOL and native USDC on Solana are supported.")
        }
        val ref = params["reference"]?.also { key(it) }
        return PayTo(recipient, asset, params["amount"]?.let { asset.units(it) }, ref)
    }

    fun associated(owner: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val seeds = key(owner) + key(TOKEN_ID) + key(USDC_MINT)
        val suffix = key(ATA_ID) + "ProgramDerivedAddress".encodeToByteArray()
        for (bump in 255 downTo 0) {
            val hash = digest.digest(seeds + bump.toByte() + suffix)
            if (!Ed25519.validatePublicKeyPartial(hash, 0)) return Base58.encodeToString(hash)
        }
        throw PaymentProblem("Could not derive a token account.")
    }

    // All vector counts in these two legacy messages are < 128 (one compact-u16 byte).
    fun message(sender:String, to:PayTo, hash:String, createAccount:Boolean):ByteArray {
        wallet(sender)
        wallet(to.recipient)
        ensurePay(to.recipient != sender, "Choose a different wallet.")
        val amount = to.amount ?: throw PaymentProblem("Enter an amount.")
        ensurePay(amount > 0, "Invalid amount.")
        val spl = to.asset == Currency.USDC
        require(!createAccount || spl)
        val keys = if (spl) mutableListOf(sender, associated(sender), associated(to.recipient),
            USDC_MINT, TOKEN_ID) else mutableListOf(sender, to.recipient, SYSTEM_ID)
        if (createAccount) keys.addAll(listOf(to.recipient, SYSTEM_ID, ATA_ID))
        to.reference?.let {
            ensurePay(it != to.recipient && it !in keys && it !in listOf(SYSTEM_ID, ATA_ID, TOKEN_ID),
                "Invalid payment reference.")
            keys += it
        }
        ensurePay(keys.distinct().size == keys.size, "Invalid transfer accounts.")
        val out = ByteArrayOutputStream()
        out.write(1); out.write(0); out.write(keys.size - if (spl) 3 else 2)
        out.write(keys.size)
        keys.forEach { out.write(key(it)) }
        out.write(key(hash))
        out.write(if (createAccount) 2 else 1)
        if (createAccount) {
            // Idempotent ATA creation, paid by the sender, only after explicit rent review.
            out.write(byteArrayOf(7,6,0,2,5,3,6,4,1,1))
        }
        val accounts = if (spl) byteArrayOf(1,3,2,0) else byteArrayOf(0,1)
        out.write(if (spl) 4 else 2)
        out.write(accounts.size + if (to.reference != null) 1 else 0)
        out.write(accounts)
        if (to.reference != null) out.write(keys.lastIndex)
        if (spl) out.write(byteArrayOf(10,12)) else out.write(byteArrayOf(12,2,0,0,0))
        repeat(8) { out.write((amount ushr (8 * it)).toInt()) }
        if (spl) out.write(to.asset.scale)
        return out.toByteArray()
    }

    fun unsigned(message:ByteArray) = byteArrayOf(1) + ByteArray(64) + message
    fun signature(signed:ByteArray, original:ByteArray, sender:String):String {
        ensurePay(signed.size == original.size + 65 && signed[0].toInt() == 1 &&
            signed.copyOfRange(65,signed.size).contentEquals(original) &&
            Ed25519.verify(signed, 1, key(sender), 0, original, 0, original.size),
            "Wallet returned a different transfer or signature. Nothing sent.")
        return Base58.encodeToString(signed.copyOfRange(1,65))
    }
}
