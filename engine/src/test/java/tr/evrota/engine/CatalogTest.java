package tr.evrota.engine;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/** Arac katalogu: secim listesi yalnizca Turkiye'de satilan versiyonlari icermeli. */
public class CatalogTest {
    private final List<Vehicle> all = DataLoader.defaultVehicles();

    @Test public void turkeyFilterHidesForeignVersions() {
        int tr = 0;
        for (Vehicle v : all) {
            if (v.soldTr) tr++;
            if (v.model.equals("Model 3")) assertFalse("Model 3 TR'de resmi satilmadi", v.soldTr);
            if (v.model.equals("ID.3")) assertFalse(v.soldTr);
        }
        assertTrue(tr > 100 && tr < all.size());
        assertFalse(byId("skoda-elroq-85").soldTr);
        assertTrue(byId("skoda-elroq-60").soldTr);
        assertTrue(byId("hyundai-ioniq5-58-rwd").soldTr);
    }

    @Test public void hiddenIdsStillResolveForOldSelections() {
        Vehicle v = byId("tesla-model-3-lr-awd");
        assertNotNull(v);
        assertTrue(v.usableKwh > 0);
    }

    @Test public void turkeyEntriesHaveYearsAndUniqueLabels() {
        Set<String> seen = new HashSet<>();
        for (Vehicle v : all) {
            if (!v.soldTr) continue;
            assertTrue(v.id, v.yearFrom >= 2017 && v.yearTo >= v.yearFrom);
            assertTrue("Ayni marka/modelde ayni etiket: " + v.id,
                    seen.add(v.brand + "|" + v.model + "|" + v.usableKwh + "|" + v.variant));
        }
    }

    @Test public void faceliftLabelsPresent() {
        assertTrue(byId("hyundai-ioniq5-63-rwd").variant.contains("Makyajlı"));
        assertTrue(byId("hyundai-ioniq5-58-rwd").variant.contains("Makyaj öncesi"));
        assertTrue(byId("kia-ev6-63-rwd").variant.contains("Makyajlı"));
    }

    private Vehicle byId(String id) {
        for (Vehicle v : all) if (v.id.equals(id)) return v;
        return null;
    }
}
