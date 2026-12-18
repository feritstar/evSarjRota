package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Sarj isletmecilerinin indirim kampanyalari (0.61). Kaynak: repodaki data/campaigns/campaigns.json (uygulama
 * guncellemesi gerekmeden degisir); yoksa uygulamaya gomulu kopya. Suresi gecenler gosterilmez.
 */
public final class Campaigns {
    public static final class Item {
        public final String id, operator, title, detail, who, source, url;
        /** Son gun (yyyy-MM-dd, o gun dahil); null: belirtilmemis. */
        public final String until;
        /** Yalniz haftanin bu gunu (1 Pazartesi … 7 Pazar); 0: her gun. */
        public final int weekday;
        /** Yalniz ayin bu gunu; -1: ayin son gunu; 0: her gun. */
        public final int monthday;

        Item(String id, String operator, String title, String detail, String who, String until, int weekday, int monthday, String source, String url) {
            this.id = id; this.operator = operator; this.title = title; this.detail = detail; this.who = who;
            this.until = until; this.weekday = weekday; this.monthday = monthday; this.source = source; this.url = url;
        }

        /** Belli gunlere bagli kampanya mi (haftanin/ayin gunu). */
        public boolean dayBound() { return weekday != 0 || monthday != 0; }

        /** today: yyyy-MM-dd. Son gunu gecmemisse gecerli. */
        public boolean activeOn(String today) { return until == null || until.compareTo(today) >= 0; }

        /** Bugun kullanilabilir mi. dow: 1 Pazartesi … 7 Pazar; dom: ayin gunu; lastDom: ayin son gunu mu. */
        public boolean usableToday(String today, int dow, int dom, boolean lastDom) {
            if (!activeOn(today)) return false;
            if (weekday != 0 && weekday != dow) return false;
            if (monthday == -1 && !lastDom) return false;
            if (monthday > 0 && monthday != dom) return false;
            return true;
        }
    }

    public final String updated;
    public final List<Item> items;

    public Campaigns(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        updated = MiniJson.str(root, "updated", null);
        List<Item> l = new ArrayList<>();
        Object arr = root.get("items");
        if (arr instanceof List) for (Object o : MiniJson.arr(arr)) {
            Map<String, Object> m = MiniJson.obj(o);
            String title = MiniJson.str(m, "title", null), op = MiniJson.str(m, "operator", null);
            if (title == null || op == null) continue;
            l.add(new Item(MiniJson.str(m, "id", op + "/" + title), op, title, MiniJson.str(m, "detail", ""),
                    MiniJson.str(m, "who", null), MiniJson.str(m, "until", null), (int) MiniJson.num(m, "weekday", 0),
                    (int) MiniJson.num(m, "monthday", 0),
                    MiniJson.str(m, "source", null), MiniJson.str(m, "url", null)));
        }
        items = Collections.unmodifiableList(l);
    }

    public static Campaigns embedded() { return new Campaigns(DataLoader.resource("/tr/evrota/data/campaigns.json")); }

    /** Suresi gecmemis kampanyalar: once son gunu yakin olanlar, sonra suresi belirtilmeyenler. */
    public List<Item> active(String today) {
        List<Item> l = new ArrayList<>();
        for (Item i : items) if (i.activeOn(today)) l.add(i);
        l.sort((a, b) -> {
            if (a.until == null && b.until == null) return a.operator.compareToIgnoreCase(b.operator);
            if (a.until == null) return 1;
            if (b.until == null) return -1;
            return a.until.compareTo(b.until);
        });
        return l;
    }

    /** yyyy-MM-dd ve haftanin gunu (1 Pazartesi … 7 Pazar) */
    public static String today(Calendar c) {
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }
    public static int dow(Calendar c) { int d = c.get(Calendar.DAY_OF_WEEK); return d == Calendar.SUNDAY ? 7 : d - 1; }
}
