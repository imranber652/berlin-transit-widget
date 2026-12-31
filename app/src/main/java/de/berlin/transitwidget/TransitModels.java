package de.berlin.transitwidget;

import java.util.ArrayList;
import java.util.List;

public final class TransitModels {

    public static final class StopItem {
        public final String id;
        public final String name;
        public final String kind;
        public final double lat;
        public final double lon;
        public final int distanceM;

        public StopItem(String id, String name, String kind, double lat, double lon, int distanceM) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.lat = lat;
            this.lon = lon;
            this.distanceM = distanceM;
        }
    }

    public static final class Departure {
        public final String tripId;
        public final String lineName;
        public final String product;
        public final String direction;
        public final String stopName;
        public final int stopDistanceM;
        public final long epochMillis;
        public final int delaySec;
        public final boolean realtime;
        public final List<Long> extraEpochs = new ArrayList<>();

        public Departure(String tripId, String lineName, String product, String direction,
                         String stopName, int stopDistanceM, long epochMillis,
                         int delaySec, boolean realtime) {
            this.tripId = tripId;
            this.lineName = lineName;
            this.product = product;
            this.direction = direction;
            this.stopName = stopName;
            this.stopDistanceM = stopDistanceM;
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
        public final String headerLabel;
        public final int stationCount;
        public final List<Departure> departures;
        public final WeatherInfo weather;
        public final long fetchedAtMillis;
        public final boolean live;
        public final String apiSource;
        public final String statusMessage;

        public Snapshot(String headerLabel, int stationCount, List<Departure> departures,
                        WeatherInfo weather, long fetchedAtMillis, boolean live,
                        String apiSource, String statusMessage) {
            this.headerLabel = headerLabel;
            this.stationCount = stationCount;
            this.departures = departures;
            this.weather = weather;
            this.fetchedAtMillis = fetchedAtMillis;
            this.live = live;
            this.apiSource = apiSource;
            this.statusMessage = statusMessage;
        }
    }
}
