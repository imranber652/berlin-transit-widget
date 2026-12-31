package de.berlin.transitwidget;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView tvStatus;
    private TextView tvSelectedStop;
    private TextView tvNearbyList;
    private ImageView imgPreview;
    private EditText etSearch;
    private LinearLayout llResults;

    private Switch swKeepAlive, swShowStation, swShowWeather, swCubeEnable, swCubeOnlyChange;
    private CheckBox cbSubway, cbSuburban, cbRegional, cbTram, cbBus;
    private Spinner spInterval, spRadius, spGroupMode, spRows, spCubeInterval;
    private EditText etCubeIp;

    private final int[] intervalValues = {30, 60, 120, 300};
    private final String[] intervalLabels = {"Every 30 sec", "Every 1 min (recommended)", "Every 2 min", "Every 5 min"};

    private final int[] radiusValues = {0, 350, 600, 900};
    private final String[] radiusLabels = {
            "Only 1 selected stop",
            "Nearby within 350m (closest stops)",
            "Nearby within 600m (recommended)",
            "Nearby within 900m (wide area)"
    };

    private final int[] groupValues = {Prefs.GROUP_BOTH_WAYS, Prefs.GROUP_RAW, Prefs.GROUP_ONE_LINE};
    private final String[] groupLabels = {
            "Both ways per line (recommended)",
            "Every departure (chronological)",
            "Compact (1 card per line)"
    };

    private final int[] rowValues = {3, 4, 5, 6, 8};
    private final String[] rowLabels = {"3 cards", "4 cards", "5 cards", "6 cards (great for Duo)", "8 cards (dense)"};

    private final int[] cubeIntervalValues = {30, 60, 90, 120, 180};
    private final String[] cubeIntervalLabels = {"Every 30 sec (higher wear)", "Every 60 sec", "Every 90 sec (safe)", "Every 2 min", "Every 3 min"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tv_status);
        tvSelectedStop = findViewById(R.id.tv_selected_stop);
        tvNearbyList = findViewById(R.id.tv_nearby_list);
        imgPreview = findViewById(R.id.img_preview);
        etSearch = findViewById(R.id.et_search_stop);
        llResults = findViewById(R.id.ll_search_results);

        swKeepAlive = findViewById(R.id.sw_keep_alive);
        spInterval = findViewById(R.id.sp_interval);
        spRadius = findViewById(R.id.sp_radius);

        cbSubway = findViewById(R.id.cb_subway);
        cbSuburban = findViewById(R.id.cb_suburban);
        cbRegional = findViewById(R.id.cb_regional);
        cbTram = findViewById(R.id.cb_tram);
        cbBus = findViewById(R.id.cb_bus);
        spGroupMode = findViewById(R.id.sp_group_mode);
        spRows = findViewById(R.id.sp_rows);
        swShowStation = findViewById(R.id.sw_show_station);
        swShowWeather = findViewById(R.id.sw_show_weather);

        swCubeEnable = findViewById(R.id.sw_cube_enable);
        swCubeOnlyChange = findViewById(R.id.sw_cube_only_changed);
        etCubeIp = findViewById(R.id.et_cube_ip);
        spCubeInterval = findViewById(R.id.sp_cube_interval);

        setupSpinner(spInterval, intervalLabels);
        setupSpinner(spRadius, radiusLabels);
        setupSpinner(spGroupMode, groupLabels);
        setupSpinner(spRows, rowLabels);
        setupSpinner(spCubeInterval, cubeIntervalLabels);

        loadPrefsIntoUi();

        Button btnSearch = findViewById(R.id.btn_search_stop);
        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runLocationSearch(); }
        });

        Button btnRescan = findViewById(R.id.btn_rescan_nearby);
        btnRescan.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                savePrefsFromUi();
                scanNearbyAndRefresh();
            }
        });

        Button btnRefresh = findViewById(R.id.btn_refresh_now);
        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                savePrefsFromUi();
                refreshAndPreview();
            }
        });

        Button btnBattery = findViewById(R.id.btn_battery_settings);
        btnBattery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                            "Open Settings -> Apps -> Battery optimization", Toast.LENGTH_LONG).show();
                }
            }
        });

        Button btnSave = findViewById(R.id.btn_save);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                savePrefsFromUi();
                WidgetScheduler.scheduleNext(MainActivity.this);
                if (Prefs.isKeepAliveEnabled(MainActivity.this) || Prefs.isCubeEnabled(MainActivity.this)) {
                    TransitSyncService.ensureRunning(MainActivity.this);
                } else {
                    TransitSyncService.stop(MainActivity.this);
                }
                scanNearbyAndRefresh();
                Toast.makeText(MainActivity.this, "Saved & live sync active", Toast.LENGTH_SHORT).show();
            }
        });

        Button btnPushCube = findViewById(R.id.btn_push_cube);
        btnPushCube.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                savePrefsFromUi();
                pushCubeTest();
            }
        });

        renderPreview(TransitApi.loadCachedSnapshot(this));
        if (Prefs.isKeepAliveEnabled(this) || Prefs.isCubeEnabled(this)) {
            TransitSyncService.ensureRunning(this);
        }
        WidgetScheduler.scheduleNext(this);
        refreshAndPreview();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        exec.shutdownNow();
    }

    private void setupSpinner(Spinner sp, String[] items) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(adapter);
    }

    private void loadPrefsIntoUi() {
        swKeepAlive.setChecked(Prefs.isKeepAliveEnabled(this));
        spInterval.setSelection(indexOf(intervalValues, Prefs.getRefreshSec(this), 1));
        spRadius.setSelection(indexOf(radiusValues, Prefs.getNearbyRadiusM(this), 2));

        tvSelectedStop.setText("Home: " + Prefs.getStopName(this));
        updateNearbySummaryText();

        cbSubway.setChecked(Prefs.showSubway(this));
        cbSuburban.setChecked(Prefs.showSuburban(this));
        cbRegional.setChecked(Prefs.showRegional(this));
        cbTram.setChecked(Prefs.showTram(this));
        cbBus.setChecked(Prefs.showBus(this));
        spGroupMode.setSelection(indexOf(groupValues, Prefs.getGroupMode(this), 0));
        spRows.setSelection(indexOf(rowValues, Prefs.getMaxRows(this), 3));
        swShowStation.setChecked(Prefs.showStationOnCards(this));
        swShowWeather.setChecked(Prefs.showWeatherHeader(this));

        swCubeEnable.setChecked(Prefs.isCubeEnabled(this));
        swCubeOnlyChange.setChecked(Prefs.isCubeOnlyOnChange(this));
        etCubeIp.setText(Prefs.getCubeIp(this));
        spCubeInterval.setSelection(indexOf(cubeIntervalValues, Prefs.getCubeIntervalSec(this), 2));
    }

    private void updateNearbySummaryText() {
        List<TransitModels.StopItem> stops = Prefs.getActiveStops(this);
        if (stops.isEmpty()) {
            tvNearbyList.setText("Active stations: none yet — tap Find Nearby Stations.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Active stations (").append(stops.size()).append("): ");
        for (int i = 0; i < stops.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(stops.get(i).name.replace(" (Berlin)", ""));
            if (stops.get(i).distanceM > 0) {
                sb.append(" (").append(stops.get(i).distanceM).append("m)");
            }
        }
        tvNearbyList.setText(sb.toString());
    }

    private void savePrefsFromUi() {
        Prefs.saveOptions(
                this,
                swKeepAlive.isChecked(),
                intervalValues[spInterval.getSelectedItemPosition()],
                radiusValues[spRadius.getSelectedItemPosition()],
                cbSubway.isChecked(),
                cbSuburban.isChecked(),
                cbRegional.isChecked(),
                cbTram.isChecked(),
                cbBus.isChecked(),
                groupValues[spGroupMode.getSelectedItemPosition()],
                rowValues[spRows.getSelectedItemPosition()],
                swShowStation.isChecked(),
                swShowWeather.isChecked(),
                swCubeEnable.isChecked(),
                swCubeOnlyChange.isChecked(),
                etCubeIp.getText().toString(),
                cubeIntervalValues[spCubeInterval.getSelectedItemPosition()]
        );
    }

    private int indexOf(int[] arr, int val, int fallback) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == val) return i;
        }
        return fallback;
    }

    private void runLocationSearch() {
        final String query = etSearch.getText().toString().trim();
        if (query.length() < 2) {
            tvStatus.setText("Type at least 2 letters (street address or station name).");
            return;
        }
        tvStatus.setText("Searching BVG/VBB for '" + query + "'...");
        llResults.removeAllViews();

        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<TransitModels.StopItem> items = TransitApi.searchLocations(query);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            llResults.removeAllViews();
                            if (items.isEmpty()) {
                                tvStatus.setText("No addresses or stops found for '" + query + "'.");
                                return;
                            }
                            tvStatus.setText("Tap your address or station below:");
                            for (final TransitModels.StopItem s : items) {
                                Button b = new Button(MainActivity.this);
                                b.setAllCaps(false);
                                String tag = "address".equals(s.kind) ? "[ADDRESS] " : "[STOP] ";
                                b.setText(tag + s.name);
                                b.setOnClickListener(new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        Prefs.setHomeAnchor(MainActivity.this, s.id, s.name, s.kind, s.lat, s.lon);
                                        tvSelectedStop.setText("Home: " + s.name);
                                        llResults.removeAllViews();
                                        savePrefsFromUi();
                                        scanNearbyAndRefresh();
                                    }
                                });
                                llResults.addView(b);
                            }
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            tvStatus.setText("Search error: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private void scanNearbyAndRefresh() {
        final int radius = Prefs.getNearbyRadiusM(this);
        tvStatus.setText(radius > 0
                ? ("Finding nearby stations within " + radius + "m...")
                : "Loading selected stop...");
        exec.execute(new Runnable() {
            @Override
            public void run() {
                List<TransitModels.StopItem> nearby = TransitApi.findNearbyStations(
                        Prefs.getLat(MainActivity.this),
                        Prefs.getLon(MainActivity.this),
                        radius,
                        Prefs.getStopId(MainActivity.this),
                        Prefs.getStopName(MainActivity.this));
                Prefs.saveNearbyStops(MainActivity.this, nearby);
                final TransitModels.Snapshot snap = TransitApi.fetchSnapshot(MainActivity.this);
                BerlinTransitWidget.pushSnapshotToAll(MainActivity.this, snap);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        updateNearbySummaryText();
                        renderPreview(snap);
                        tvStatus.setText(snap.statusMessage);
                    }
                });
            }
        });
    }

    private void refreshAndPreview() {
        tvStatus.setText("Fetching live departures (BVG/VBB)...");
        exec.execute(new Runnable() {
            @Override
            public void run() {
                final TransitModels.Snapshot snap = TransitApi.fetchSnapshot(MainActivity.this);
                BerlinTransitWidget.pushSnapshotToAll(MainActivity.this, snap);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        updateNearbySummaryText();
                        renderPreview(snap);
                        tvStatus.setText(snap.statusMessage);
                    }
                });
            }
        });
    }

    private void renderPreview(TransitModels.Snapshot snap) {
        Bitmap bmp = TransitRenderer.render(snap, 540, 540,
                Prefs.getMaxRows(this), Prefs.showWeatherHeader(this),
                Prefs.showStationOnCards(this), false);
        imgPreview.setImageBitmap(bmp);
    }

    private void pushCubeTest() {
        final String ip = etCubeIp.getText().toString().trim();
        tvStatus.setText("Sending 240x240 frame to " + ip + "...");
        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    TransitModels.Snapshot snap = TransitApi.fetchSnapshot(MainActivity.this);
                    byte[] jpg = TransitRenderer.renderCubeJpeg(snap);
                    TransitApi.pushJpegToUltra(ip, jpg);
                    String sig = TransitRenderer.computeCubeSignature(snap, 3);
                    Prefs.saveCubePushState(MainActivity.this, System.currentTimeMillis(), sig);
                    final int kb = Math.max(1, jpg.length / 1024);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            tvStatus.setText("Sent " + kb + " KB JPEG to " + ip + " OK!");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            tvStatus.setText("Cube push failed: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }
}
