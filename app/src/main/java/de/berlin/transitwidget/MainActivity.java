package de.berlin.transitwidget;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    private ImageView imgPreview;
    private EditText etSearch;
    private LinearLayout llResults;

    private CheckBox cbSubway, cbSuburban, cbRegional, cbTram, cbBus;
    private Switch swGroupLines, swShowWeather, swCubeEnable;
    private Spinner spRows, spInterval, spCubeInterval;
    private EditText etCubeIp;

    private final int[] rowValues = {3, 4, 5};
    private final String[] rowLabels = {"3 cards (compact / cube)", "4 cards (balanced)", "5 cards (tall Duo slot)"};

    private final int[] intervalValues = {60, 120, 300, 900};
    private final String[] intervalLabels = {"Every 1 min", "Every 2 min", "Every 5 min", "Every 15 min"};

    private final int[] cubeIntervalValues = {90, 120, 180};
    private final String[] cubeIntervalLabels = {"Every 90 sec", "Every 2 min", "Every 3 min"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tv_status);
        tvSelectedStop = findViewById(R.id.tv_selected_stop);
        imgPreview = findViewById(R.id.img_preview);
        etSearch = findViewById(R.id.et_search_stop);
        llResults = findViewById(R.id.ll_search_results);

        cbSubway = findViewById(R.id.cb_subway);
        cbSuburban = findViewById(R.id.cb_suburban);
        cbRegional = findViewById(R.id.cb_regional);
        cbTram = findViewById(R.id.cb_tram);
        cbBus = findViewById(R.id.cb_bus);
        swGroupLines = findViewById(R.id.sw_group_lines);
        swShowWeather = findViewById(R.id.sw_show_weather);
        spRows = findViewById(R.id.sp_rows);
        spInterval = findViewById(R.id.sp_interval);

        swCubeEnable = findViewById(R.id.sw_cube_enable);
        etCubeIp = findViewById(R.id.et_cube_ip);
        spCubeInterval = findViewById(R.id.sp_cube_interval);

        setupSpinner(spRows, rowLabels);
        setupSpinner(spInterval, intervalLabels);
        setupSpinner(spCubeInterval, cubeIntervalLabels);

        loadPrefsIntoUi();

        Button btnSearch = findViewById(R.id.btn_search_stop);
        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runStopSearch();
            }
        });

        Button btnRefresh = findViewById(R.id.btn_refresh_now);
        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                savePrefsFromUi();
                refreshAndPreview();
            }
        });

        Button btnSave = findViewById(R.id.btn_save);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                savePrefsFromUi();
                WidgetScheduler.scheduleNext(MainActivity.this);
                refreshAndPreview();
                Toast.makeText(MainActivity.this, "Saved & updating widget", Toast.LENGTH_SHORT).show();
            }
        });

        Button btnPushCube = findViewById(R.id.btn_push_cube);
        btnPushCube.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                savePrefsFromUi();
                pushCubeTest();
            }
        });

        // Show cached preview instantly, then fetch live data
        TransitModels.Snapshot cached = TransitApi.loadCachedSnapshot(this);
        renderPreview(cached);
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
        tvSelectedStop.setText("Selected: " + Prefs.getStopName(this) + " (" + Prefs.getStopId(this) + ")");
        cbSubway.setChecked(Prefs.showSubway(this));
        cbSuburban.setChecked(Prefs.showSuburban(this));
        cbRegional.setChecked(Prefs.showRegional(this));
        cbTram.setChecked(Prefs.showTram(this));
        cbBus.setChecked(Prefs.showBus(this));
        swGroupLines.setChecked(Prefs.groupByLine(this));
        swShowWeather.setChecked(Prefs.showWeatherHeader(this));

        spRows.setSelection(indexOf(rowValues, Prefs.getMaxRows(this), 1));
        spInterval.setSelection(indexOf(intervalValues, Prefs.getRefreshSec(this), 0));

        swCubeEnable.setChecked(Prefs.isCubeEnabled(this));
        etCubeIp.setText(Prefs.getCubeIp(this));
        spCubeInterval.setSelection(indexOf(cubeIntervalValues, Prefs.getCubeIntervalSec(this), 1));
    }

    private void savePrefsFromUi() {
        Prefs.saveOptions(
                this,
                cbSubway.isChecked(),
                cbSuburban.isChecked(),
                cbRegional.isChecked(),
                cbTram.isChecked(),
                cbBus.isChecked(),
                swGroupLines.isChecked(),
                swShowWeather.isChecked(),
                rowValues[spRows.getSelectedItemPosition()],
                intervalValues[spInterval.getSelectedItemPosition()],
                swCubeEnable.isChecked(),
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

    private void runStopSearch() {
        final String query = etSearch.getText().toString().trim();
        if (query.length() < 2) {
            tvStatus.setText("Type at least 2 letters to search a Berlin stop.");
            return;
        }
        tvStatus.setText("Searching BVG stops for '" + query + "'...");
        llResults.removeAllViews();

        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<TransitModels.StopItem> stops = TransitApi.searchStops(query);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            llResults.removeAllViews();
                            if (stops.isEmpty()) {
                                tvStatus.setText("No stops found for '" + query + "'.");
                                return;
                            }
                            tvStatus.setText("Tap a stop below to select it:");
                            for (final TransitModels.StopItem s : stops) {
                                Button b = new Button(MainActivity.this);
                                b.setAllCaps(false);
                                b.setText(s.name + "  [" + s.id + "]");
                                b.setOnClickListener(new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        Prefs.setStop(MainActivity.this, s.id, s.name, s.lat, s.lon);
                                        tvSelectedStop.setText("Selected: " + s.name + " (" + s.id + ")");
                                        llResults.removeAllViews();
                                        savePrefsFromUi();
                                        refreshAndPreview();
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

    private void refreshAndPreview() {
        tvStatus.setText("Fetching live departures from BVG...");
        exec.execute(new Runnable() {
            @Override
            public void run() {
                final TransitModels.Snapshot snap = BerlinTransitWidget.refreshNowSync(MainActivity.this);
                WidgetScheduler.scheduleNext(MainActivity.this);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        renderPreview(snap);
                        tvStatus.setText(snap.statusMessage);
                    }
                });
            }
        });
    }

    private void renderPreview(TransitModels.Snapshot snap) {
        Bitmap bmp = TransitRenderer.render(snap, 540, 540,
                Prefs.getMaxRows(this), Prefs.showWeatherHeader(this), false);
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
                    Prefs.setLastCubePushMs(MainActivity.this, System.currentTimeMillis());
                    final int kb = Math.max(1, jpg.length / 1024);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            tvStatus.setText("Sent " + kb + " KB JPEG to cube at " + ip + " OK!");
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
