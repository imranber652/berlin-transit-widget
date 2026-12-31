package de.berlin.transitwidget;

import java.util.ArrayList;
import java.util.List;

public final class TransitModels {

    public static final class StopItem {
        public final String id;
        public final String name;
        public final double lat;
        public final double lon;

        public StopItem(String id, String name, double lat, double lon) {
            this.id = id;
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }
    }

    public static final class Departure {
        public final String lineName;
        public final String product;
        public final String direction;
        public final long epochMillis;
        public final int delaySec;
        public final boolean realtime;
        public final List<Integer> extraMinutes = new ArrayList<>();

        public Departure(String lineName, String product, String direction,
                         long epochMillis, int delaySec, boolean realtime) {
            this.lineName = lineName;
            this.product = product;
            this.direction = direction;
            this.epochMillis = epochMillis;
            this.delaySec = delaySec;
            this.realtime = realtime;
        }
    }

    public static final class WeatherInfo {
        public final int tempC;
        public final int weatherCode;
        public final boolean valid;

        public WeatherInfo(int tempC, int weatherCode, boolean valid) {
            this.tempC = tempC;
            this.weatherCode = weatherCode;
            this.valid = valid;
        }
    }

    public static final class Snapshot {
        public final String stopName;
        public final List<Departure> departures;
        public final WeatherInfo weather;
        public final long updatedAtMillis;
        public final boolean live;
        public final String statusMessage;

        public Snapshot(String stopName, List<Departure> departures, WeatherInfo weather,
                        long updatedAtMillis, boolean live, String statusMessage) {
            this.stopName = stopName;
            this.departures = departures;
            this.weather = weather;
            this.updatedAtMillis = updatedAtMillis;
            this.live = live;
            this.statusMessage = statusMessage;
        }
    }
}
