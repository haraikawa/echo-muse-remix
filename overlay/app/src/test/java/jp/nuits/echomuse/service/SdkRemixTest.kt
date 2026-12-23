package jp.nuits.echomuse.service

import jp.nuits.muse.protocol.CommandFailure
import jp.nuits.muse.protocol.GadgetStateStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SdkRemixTest {
    @get:Rule val temp=TemporaryFolder()

    @Test fun oldPairingLoadsWithoutModification(){
        val dir=temp.newFolder()
        val file=dir.resolve("pairing.json")
        val fixture=JSONObject().put("node_id","echo-000000").put("pairing_id","test-owner")
            .put("access_token","fixture").put("refresh_token","fixture")
            .put("preferred_vm_id","test-vm").toString()
        file.writeText(fixture)
        val store=GadgetStateStore(dir)
        assertEquals("test-owner",store.loadPairing()?.pairingId)
        assertEquals("test-vm",store.loadPairing()?.preferredVmId)
        assertEquals(fixture,file.readText())
        file.writeText(JSONObject(fixture).apply { remove("pairing_id") }.toString())
        assertNull(store.loadPairing())
    }

    @Test fun registrationCoversOnlyRemixCommands(){
        val specs=EchoMuseRuntime.remixSpecs()
        val cmds=remixCommands(specs,{false}){_,_->error("must not run during registration")}
        assertEquals(setOf("music.nowplaying","music.search","music.play","music.control",
            "camera.snapshot","memo.append","display.dashboard"),cmds.map{it.name}.toSet())
    }

    @Test fun resultsAreNotDoubleWrapped(){
        val payload=JSONObject().put("delivery","paired")
        assertSame(payload,unwrapResult(JSONObject().put("ok",true).put("payload",payload)))
        val err=JSONObject().put("code","invalid_dashboard_reply").put("reason","missing_request_id")
        val failure=assertThrows(CommandFailure::class.java){
            unwrapResult(JSONObject().put("ok",false).put("error",err.toString()))
        }
        assertEquals("invalid_dashboard_reply",failure.code)
        assertEquals("missing_request_id",failure.message)
    }

    @Test fun receiptMustBeForTheRegisteredSide(){
        val receipt=JSONObject().put("session_id","side").put("is_thread",true)
        assertTrue(dashboardAccepted(200,receipt,"side"))
        assertTrue(dashboardAccepted(200,JSONObject().put("result",receipt),"side"))
        assertFalse(dashboardAccepted(200,receipt,"other"))
        assertFalse(dashboardAccepted(409,receipt,"side"))
        assertFalse(dashboardAccepted(200,null,"side"))
        assertFalse(dashboardAccepted(200,receipt.put("is_thread",false),"side"))
        assertFalse(dashboardAccepted(200,receipt.put("is_thread","true"),"side"))
    }
}
