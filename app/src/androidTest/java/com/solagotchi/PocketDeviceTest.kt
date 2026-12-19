package com.solagotchi

import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class PocketDeviceTest {
    @Test fun encryptedAddressSurvivesReopeningRemovalAndRestore(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val store=PocketStore(ctx)
        val before=store.all()
        val password=UUID.randomUUID().toString()
        val file=PocketArchive.newWallet(password.encodeToByteArray())
        val owner=PocketArchive.address(file)
        check(owner !in before)
        try {
            assertEquals(owner,store.install(file))
            assertFalse(runCatching{store.install(file)}.isSuccess)
            val reopened=PocketStore(ctx)
            assertTrue(owner in reopened.all())
            val backup=reopened.data(owner)
            assertArrayEquals(file,backup)
            reopened.remove(owner)
            assertEquals(before,store.all())
            assertEquals(owner,store.install(backup))
            val msg=PayWire.message(owner,PayTo("J2xccRtuG43drESLYznHhLhQkLTdfepcKYbiQ9BsJVaf",Currency.SOL,123L),SOL,false)
            val sig=PocketArchive.unlocked(store.data(owner),owner,password.encodeToByteArray()){PocketArchive.sign(it,owner,msg)}
            assertTrue(PayWire.signature(byteArrayOf(1)+sig+msg,msg,owner).isNotEmpty())
        } finally {store.remove(owner)}
        assertEquals(before,store.all())
    }
}
