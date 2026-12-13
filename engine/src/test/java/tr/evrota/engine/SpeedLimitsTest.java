package tr.evrota.engine;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SpeedLimitsTest {
    @Test public void polylineRoundTrip() {
        List<double[]> p = Arrays.asList(new double[]{39.97, 32.63}, new double[]{40.22, 35.162}, new double[]{40.2201, 35.1625});
        List<double[]> d = RouteBuilder.decodePolyline6(SpeedLimits.encodePolyline6(p));
        assertEquals(3, d.size());
        for (int i = 0; i < 3; i++) { assertEquals(p.get(i)[0], d.get(i)[0], 1e-6); assertEquals(p.get(i)[1], d.get(i)[1], 1e-6); }
    }

    @Test public void parsesEdgesSkipsUnknownAndImplausible() {
        String j = "{\"edges\":[{\"length\":1.0,\"speed_limit\":50},{\"length\":1.0,\"speed_limit\":50},{\"length\":2.0,\"speed_limit\":0},"
            + "{\"length\":1.0,\"speed_limit\":82},{\"length\":5.0,\"speed_limit\":110},{\"length\":1.0}]}";
        SpeedLimits s = SpeedLimits.parse(j, 11.0);
        assertEquals(50, s.at(0.5));
        assertEquals(50, s.at(1.5));   // birlesen kesit
        assertEquals(0, s.at(3.0));    // bilinmiyor
        assertEquals(0, s.at(4.5));    // 82: supheli, gosterilmez
        assertEquals(110, s.at(7.0));
        assertEquals(0, s.at(10.5));
        assertEquals(2, s.segments());
    }

    @Test public void scalesToLineLength() {
        String j = "{\"edges\":[{\"length\":1.0,\"speed_limit\":90},{\"length\":1.0,\"speed_limit\":120}]}";
        SpeedLimits s = SpeedLimits.parse(j, 4.0);
        assertEquals(90, s.at(1.9));
        assertEquals(120, s.at(2.1));
    }
}
