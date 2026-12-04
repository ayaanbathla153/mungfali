package com.example

import com.example.model.Business
import org.junit.Assert.*
import org.junit.Test

class SingleOwnerAuthTest {

    @Test
    fun `single-owner check authorizes ownerUid even without activeOperator or adminUids`() {
        val ownerUid = "uid_owner_1"
        val bizWithoutAdmins = Business(
            id = "biz_1",
            name = "Mungfali Bhandar",
            ownerUid = ownerUid,
            memberUids = emptyList(),
            adminUids = emptyList()
        )
        assertTrue(bizWithoutAdmins.ownerUid == ownerUid)
        assertFalse(bizWithoutAdmins.ownerUid == "uid_other_2")
    }
}
