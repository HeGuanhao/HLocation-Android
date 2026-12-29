package io.github.heguanhao.hlocation;

/** Single-threaded owner of the test providers. The journal only holds provider flags. */
final class MockSession {
    static final int GPS = 1;
    static final int NETWORK = 2;

    interface Driver {
        int pending();
        void remember(int mask);
        boolean allowed();
        boolean hasNetwork();
        void add(int provider);
        void send(int provider, double lat, double lon);
        void remove(int provider);
    }

    static final class Point {
        final double lat;
        final double lon;

        Point(double lat, double lon) {
            if (!Double.isFinite(lat) || !Double.isFinite(lon) ||
                    Math.abs(lat) > 90 || Math.abs(lon) > 180) {
                throw new IllegalArgumentException("坐标超出范围");
            }
            this.lat = lat;
            this.lon = lon;
        }

        static Point parseGps(String input) {
            String[] values = input.trim().split("\\s*[,，]\\s*|\\s+", -1);
            if (values.length != 2) throw new IllegalArgumentException();
            for (String value : values) {
                if (!value.matches("[-+]?\\d{1,3}(\\.\\d+)?")) throw new IllegalArgumentException();
            }
            return new Point(Double.parseDouble(values[1]), Double.parseDouble(values[0]));
        }
    }

    private final Driver driver;
    private int providers;
    private Point active;

    MockSession(Driver driver) {
        this.driver = driver;
        providers = driver.pending() & (GPS | NETWORK);
    }

    Point active() { return active; }
    boolean needsCleanup() { return active == null && providers != 0; }

    private void install(int provider) {
        // Write first so a process death between add() and send() is recoverable.
        driver.remember(providers | provider);
        providers |= provider;
        driver.add(provider);
    }

    void apply(Point next) {
        if (next == null) throw new IllegalArgumentException("请先选择坐标");
        if (needsCleanup() && !stop()) throw new IllegalStateException("尚未清理上次模拟");
        try {
            if (!driver.allowed()) throw new SecurityException();
            if (active == null) {
                install(GPS);
                if (driver.hasNetwork()) install(NETWORK);
            }
            driver.send(GPS, next.lat, next.lon);
            if ((providers & NETWORK) != 0) driver.send(NETWORK, next.lat, next.lon);
            active = next;
        } catch (RuntimeException failure) {
            stop();
            throw failure;
        }
    }

    boolean stop() {
        active = null;
        if (providers == 0) return true;
        // A vendor can reject one removal. Still try the other and keep failed
        // entries for a retry after the user restores the developer setting.
        for (int id : new int[]{NETWORK, GPS}) {
            if ((providers & id) == 0) continue;
            try {
                if (!driver.allowed()) break;
                driver.remove(id);
                providers &= ~id;
            } catch (RuntimeException ignored) {
                // No success message until all providers have been released.
            }
        }
        driver.remember(providers);
        return providers == 0;
    }
}
