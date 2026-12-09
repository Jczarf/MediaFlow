package com.mediaflow.android

import org.junit.Assert.*
import org.junit.Test
import com.mediaflow.android.biblioteca.deveSalvarBackupAutomatico

class BackupAutomaticoTest {
    @Test fun somenteConteudoNovoNaoVazioComIntervaloDeUmDia() {
        val dia = 86_400_000L
        val anterior = 10L * dia
        assertTrue(deveSalvarBackupAutomatico(anterior, 0, "a", "", 1))
        assertFalse(deveSalvarBackupAutomatico(anterior + dia, anterior, "a", "a", 1))
        assertFalse(deveSalvarBackupAutomatico(anterior + dia - 1, anterior, "b", "a", 1))
        assertTrue(deveSalvarBackupAutomatico(anterior + dia, anterior, "b", "a", 1))
        assertFalse(deveSalvarBackupAutomatico(anterior - 1, anterior, "b", "a", 1))
        assertFalse(deveSalvarBackupAutomatico(anterior + dia, anterior, "b", "a", 0))
    }
}
