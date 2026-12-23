package org.Cry_Legende.sHWelcome;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SelfWelcomeTest {

    @Test
    void aNewcomerNeverWelcomesThemself() {
        UUID me = UUID.randomUUID();
        NewPlayerEntry mine = new NewPlayerEntry("Moi", me, 2000);
        NewPlayerEntry other = new NewPlayerEntry("Autre", UUID.randomUUID(), 1000);
        assertNull(SHWelcome.latest(List.of(mine), me));
        assertEquals(other, SHWelcome.latest(List.of(mine, other), me));
        assertEquals(mine, SHWelcome.latest(List.of(mine, other), UUID.randomUUID()));
    }
}
