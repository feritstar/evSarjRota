package tr.evrota.engine;

import static org.junit.Assert.*;
import org.junit.Test;

public class SharedLinkTest {
    @Test public void googlePlaceUrlPrefersPlaceCoords() {
        SharedLink s = SharedLink.parse("https://www.google.com/maps/place/T%C3%BCrk+Havac%C4%B1l%C4%B1k/@39.9,32.6,15z/data=!3m1!4b1!4m6!3m5!1s0x1:0x2!8m2!3d39.9781!4d32.6312!16s");
        assertTrue(s.hasCoords());
        assertEquals(39.9781, s.lat, 1e-6); assertEquals(32.6312, s.lon, 1e-6);
        assertEquals("Türk Havacılık", s.name);
    }
    @Test public void shareTextWithShortLinkNeedsResolve() {
        SharedLink s = SharedLink.parse("TUSAŞ Genel Müdürlük\nFethiye Mah. Havacılık Blv. No:17, Kahramankazan/Ankara\nhttps://maps.app.goo.gl/AbCdEf123");
        assertFalse(s.hasCoords());
        assertEquals("https://maps.app.goo.gl/AbCdEf123", s.shortUrl);
        assertEquals("TUSAŞ Genel Müdürlük", s.name);
    }
    @Test public void geoUriWithLabel() {
        SharedLink s = SharedLink.parse("geo:0,0?q=40.1,32.5(Fabrika)");
        assertTrue(s.hasCoords());
        assertEquals(40.1, s.lat, 1e-9); assertEquals("Fabrika", s.name);
    }
    @Test public void plainGeo() {
        SharedLink s = SharedLink.parse("geo:39.92,32.85");
        assertEquals(32.85, s.lon, 1e-9);
    }
    @Test public void queryParam() {
        SharedLink s = SharedLink.parse("https://maps.google.com/?q=Kızılay+Ankara");
        assertFalse(s.hasCoords()); assertEquals("Kızılay Ankara", s.query);
    }
    @Test public void consentWrapped() {
        SharedLink s = SharedLink.parse("https://consent.google.com/ml?continue=https://www.google.com/maps/place/X/@39.1,32.1,17z/data%3D!3d39.12!4d32.13");
        assertEquals(39.12, s.lat, 1e-9); assertEquals(32.13, s.lon, 1e-9);
    }
    @Test public void plainCoordinates() {
        SharedLink s = SharedLink.parse("39.9781, 32.6312");
        assertEquals(32.6312, s.lon, 1e-9); assertNull(s.name);
    }
}
