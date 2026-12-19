package com.solagotchi

import com.funkatronics.encoders.Base58
import org.bouncycastle.crypto.generators.SCrypt
import org.bouncycastle.math.ec.rfc8032.Ed25519
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// Fixed-width, versioned file. The KDF parameters are never provided by a file.
internal object PocketArchive {
    private val magic="PIPWLT01".encodeToByteArray()
    private val rng=SecureRandom()
    private const val HEADER=8+32+16+12
    const val SIZE=HEADER+32+16
    private fun random(n:Int)=ByteArray(n).also(rng::nextBytes)
    fun address(file:ByteArray):String {
        require(file.size==SIZE && file.copyOfRange(0,8).contentEquals(magic))
        return Base58.encodeToString(file.copyOfRange(8,40)).also { PayWire.wallet(it) }
    }
    fun read(stream:InputStream):ByteArray=stream.use {
        val bytes=ByteArray(SIZE)
        var pos=0
        while(pos<bytes.size) {
            val n=it.read(bytes,pos,bytes.size-pos)
            require(n>0)
            pos+=n
        }
        require(it.read()==-1)
        address(bytes)
        bytes
    }
    private fun crypt(mode:Int, header:ByteArray, data:ByteArray, pass:ByteArray):ByteArray {
        val key=SCrypt.generate(pass,header.copyOfRange(40,56),32768,8,3,32)
        try {
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,header,56,12))
            cipher.updateAAD(header)
            return cipher.doFinal(data)
        } finally { key.fill(0) }
    }
    private fun publicKey(seed:ByteArray)=ByteArray(32).also { Ed25519.generatePublicKey(seed,0,it,0) }
    fun newWallet(password:ByteArray):ByteArray {
        val seed=random(32)
        return try {
            require(password.size in 14..512)
            val header=magic+publicKey(seed)+random(16)+random(12)
            header+crypt(Cipher.ENCRYPT_MODE,header,seed,password)
        } finally { seed.fill(0);password.fill(0) }
    }
    fun <T> unlocked(file:ByteArray,owner:String,password:ByteArray,run:(ByteArray)->T):T {
        try {
            require(address(file)==owner)
            val seed=crypt(Cipher.DECRYPT_MODE,file.copyOfRange(0,HEADER),file.copyOfRange(HEADER,SIZE),password)
            try {
                require(MessageDigest.isEqual(publicKey(seed),PayWire.key(owner)))
                return run(seed)
            } finally { seed.fill(0) }
        } finally {password.fill(0)}
    }
    fun sign(seed:ByteArray, owner:String, message:ByteArray):ByteArray {
        require(seed.size==32 && message.isNotEmpty())
        val key=PayWire.key(owner)
        require(MessageDigest.isEqual(key,publicKey(seed)))
        val sig=ByteArray(64)
        Ed25519.sign(seed,0,message,0,message.size,sig,0)
        check(Ed25519.verify(sig,0,key,0,message,0,message.size))
        return sig
    }
}
