package com.example.myapplication;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ForumTextTest {

    @Test
    public void initials() {
        assertEquals("MR", ForumText.initials("Maya Rivera"));
        assertEquals("MR", ForumText.initials("  maya   m  rivera "));
        assertEquals("SA", ForumText.initials("salma"));
        assertEquals("A", ForumText.initials("a"));
        assertEquals("?", ForumText.initials(""));
        assertEquals("?", ForumText.initials(null));
    }

    @Test
    public void agoBuckets() {
        long now = 10_000_000_000L;
        assertEquals("just now", ForumText.ago(now, now - 30_000));
        assertEquals("just now", ForumText.ago(now, now + 5_000)); // clock skew never goes negative
        assertEquals("12 min ago", ForumText.ago(now, now - 12 * 60_000L));
        assertEquals("3 hr ago", ForumText.ago(now, now - 3 * 3_600_000L));
        assertEquals("2 d ago", ForumText.ago(now, now - 2 * 86_400_000L));
        assertEquals("3 wk ago", ForumText.ago(now, now - 21 * 86_400_000L));
    }

    @Test
    public void bodyValidation() {
        assertEquals("hello", ForumText.cleanBody("  hello \n", 500));
        assertNull(ForumText.cleanBody("   ", 500));
        assertNull(ForumText.cleanBody(null, 500));
        assertNull(ForumText.cleanBody("abcdef", 5));
        assertEquals("abcde", ForumText.cleanBody("abcde", 5));
    }

    @Test
    public void nameFromEmail() {
        assertEquals("ab123456", ForumText.nameFromEmail("ab123456@ucf.edu"));
        assertEquals("Knight", ForumText.nameFromEmail(null));
        assertEquals("Knight", ForumText.nameFromEmail("@ucf.edu"));
    }

    @Test
    public void searchMatchesWordsAnywhere() {
        assertTrue(ForumText.matchesSearch("", "anything"));
        assertTrue(ForumText.matchesSearch(null, "anything"));
        assertTrue(ForumText.matchesSearch("LIBRA", "Parked on level 3", "Libra Garage Libra"));
        assertTrue(ForumText.matchesSearch("level full", "Level 3 is full by 9", null, "Tip"));
        assertFalse(ForumText.matchesSearch("level empty", "Level 3 is full by 9"));
        assertFalse(ForumText.matchesSearch("zzz", "a", null, ""));
        assertTrue(ForumText.matchesSearch("  maya  ", "x", "Maya Rivera"));
    }
}
