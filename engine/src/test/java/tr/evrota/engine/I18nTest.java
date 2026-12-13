package tr.evrota.engine;

import static org.junit.Assert.*;
import org.junit.After;
import org.junit.Test;

public class I18nTest {
    @After public void reset() { I18n.setLang("tr"); }

    @Test public void turkishPassesThroughWithArgs() {
        I18n.setLang("tr");
        assertEquals("Durak 3 km", I18n.t("Durak {0} km", 3));
        assertEquals("{x} kalır", I18n.t("{x} kalır", 1));
    }

    @Test public void englishUsesTableOrFallsBack() {
        I18n.setLang("en");
        assertEquals("Save", I18n.t("Kaydet"));
        assertEquals("{0} min ago".replace("{0}", "5"), I18n.t("{0} dk önce", 5));
        assertEquals("Bu metin tabloda yok", I18n.t("Bu metin tabloda yok"));
    }
}
