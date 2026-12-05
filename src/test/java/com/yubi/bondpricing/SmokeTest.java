package com.yubi.bondpricing;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SmokeTest {

    @Test
    void junit5SmokeTest() {
        assertEquals(2, 1 + 1);
    }

    @Property
    boolean jqwikSmokeProperty(@ForAll int x) {
        return x + 0 == x;
    }
}
