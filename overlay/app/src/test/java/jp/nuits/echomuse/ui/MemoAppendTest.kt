package jp.nuits.echomuse.ui

import org.junit.Assert.*
import org.junit.Test

class MemoAppendTest {
    @Test fun appendOnly(){
        assertEquals("牛乳",MemoAppend.merged(""," 牛乳 "))
        assertEquals("メモ\n牛乳",MemoAppend.merged("メモ","牛乳"))
        assertEquals("前\nA\nB",MemoAppend.merged("前\n","A\r\nB"))
    }
    @Test fun rejectWithoutTruncation(){
        assertTrue(runCatching {MemoAppend.merged("前","  ")}.isFailure)
        assertTrue(runCatching {MemoAppend.merged("前","A".repeat(1001))}.isFailure)
        assertTrue(runCatching {MemoAppend.merged("前".repeat(7999),"次")}.isFailure)
    }
}
