package io.github.heguanhao.hlocation;

import java.util.ArrayList;
import java.util.List;

/** No phone, network or system settings required. */
public final class MockSessionTest {
    static final MockSession.Point A = new MockSession.Point(30.55, 114.31);
    static final MockSession.Point B = new MockSession.Point(-37.8136, 144.9631);
    static final class Fake implements MockSession.Driver {
        int journal, installed, failAdd, failSend, failRemove;
        boolean authorized = true, network = true;
        final List<String> events = new ArrayList<>();
        @Override public int pending() { return journal; }
        @Override public void remember(int value) { journal = value; }
        @Override public boolean allowed() { return authorized; }
        @Override public boolean hasNetwork() { return network; }
        @Override public void add(int id) {
            check((journal & id) != 0, "registration must be recoverable");
            check((installed & id) == 0, "duplicate provider");
            if (failAdd == id) throw new IllegalArgumentException();
            installed |= id;
            events.add("add" + id);
        }
        @Override public void send(int id, double lat, double lon) {
            check((installed & id) != 0, "sent before registration");
            if (failSend == id) throw new IllegalArgumentException();
            events.add(id + ":" + lat + "," + lon);
        }
        @Override public void remove(int id) {
            check(authorized, "revoked permission");
            if (failRemove == id) throw new SecurityException();
            installed &= ~id;
            events.add("remove" + id);
        }
    }
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    static void fails(Runnable fn) {
        try { fn.run(); } catch (RuntimeException expected) { return; }
        throw new AssertionError("expected rejection");
    }
    public static void main(String[] args) {
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -200, 200}) {
            fails(() -> new MockSession.Point(bad, 0));
            fails(() -> new MockSession.Point(0, bad));
        }
        fails(() -> new MockSession.Point(-90.0001, 0));
        new MockSession.Point(90, -180);
        new MockSession.Point(-90, 180);
        MockSession.Point parsed = MockSession.Point.parseGps(" 114.31， 30.55 ");
        check(parsed.lat == A.lat && parsed.lon == A.lon, "native input order");
        check(MockSession.Point.parseGps("-123.4 -5.6").lat == -5.6, "negative latitude");
        for (String bad : new String[]{"","NaN,3","1e2,3","30.55,114.31","1,2,","1,,2","181,1"}) {
            fails(() -> MockSession.Point.parseGps(bad));
        }
        Fake d = new Fake();
        MockSession s = new MockSession(d);
        d.authorized = false;
        fails(() -> s.apply(A));
        check(d.journal == 0 && d.events.isEmpty(), "no change without user selection");
        d.authorized = true;
        s.apply(A);
        s.apply(A);
        s.apply(B);
        check(s.active() == B && d.events.size() == 8, "refresh or update");
        check(d.events.get(6).equals("1:-37.8136,144.9631"), "GPS lat/lon order");
        check(d.events.get(7).equals("2:-37.8136,144.9631"), "network lat/lon order");
        check(s.stop() && d.installed == 0 && d.journal == 0, "stop");
        int count = d.events.size();
        check(s.stop() && d.events.size() == count, "idempotent stop");
        d.network = false;
        s.apply(B);
        check(d.journal == MockSession.GPS && d.installed == MockSession.GPS, "GPS-only device");
        s.stop();
        d.network = true;
        d.failAdd = MockSession.NETWORK;
        fails(() -> s.apply(A));
        check(s.active() == null && d.installed == 0 && d.journal == 0, "partial registration");
        d.failAdd = 0;
        s.apply(A);
        d.failSend = MockSession.NETWORK;
        fails(() -> s.apply(B));
        check(d.installed == 0 && d.journal == 0 && s.active() == null, "update failure");
        d.failSend = 0;
        s.apply(A);
        d.failRemove = MockSession.NETWORK;
        check(!s.stop() && d.journal == MockSession.NETWORK && s.needsCleanup(), "release retry");
        check(d.installed == MockSession.NETWORK, "other provider still released");
        d.failRemove = 0;
        check(s.stop() && d.journal == 0, "retry succeeds");
        s.apply(A);
        d.authorized = false;
        fails(() -> s.apply(B));
        check(s.needsCleanup() && d.journal == 3, "revocation recovery marker");
        MockSession restarted = new MockSession(d);
        check(restarted.active() == null && restarted.needsCleanup(), "no auto resume");
        check(!restarted.stop(), "do not claim recovery without permission");
        d.authorized = true;
        check(restarted.stop() && d.journal == 0 && d.installed == 0, "clean after restart");
        System.out.println("MockSession lifecycle and recovery checks passed");
    }
}
