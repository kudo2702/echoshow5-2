package vn.echoclock;

import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
    final Handler ui = new Handler(Looper.getMainLooper());
    final Locale vi = new Locale("vi", "VN");
    SharedPreferences prefs;
    FrameLayout root;
    ImageView wall, wallNext;
    TextView clock, date, weather, forecast, timerText;
    View shade, drawer;
    long lastWall, lastWeather, timerEnd;
    int h, gradient;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("p", 0);
        h = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        root = new FrameLayout(this);
        wall = image(); wallNext = image();
        gradientWall();
        shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xCC000000, 0x22000000}));
        root.addView(shade, -1, -1);

        LinearLayout left = column();
        clock = text(left, .30f); clock.setTypeface(Typeface.create("sans-serif-thin", 0));
        date = text(left, .06f);
        timerText = text(left, .07f); timerText.setTextColor(0xFFFFD27F);
        place(left, Gravity.BOTTOM | Gravity.LEFT);

        LinearLayout right = column();
        right.setGravity(Gravity.RIGHT);
        weather = text(right, .08f); weather.setGravity(Gravity.RIGHT); weather.setText("Đang tải thời tiết…");
        forecast = text(right, .042f); forecast.setGravity(Gravity.RIGHT);
        place(right, Gravity.TOP | Gravity.RIGHT);

        LinearLayout bar = new LinearLayout(this);
        button(bar, "Ứng dụng", v -> showApps());
        button(bar, "Hẹn giờ", v -> pickTimer());
        button(bar, "Cài đặt", v -> settings());
        place(bar, Gravity.BOTTOM | Gravity.RIGHT);

        timerText.setOnClickListener(v -> { timerEnd = 0; timerText.setText(""); });
        root.setOnClickListener(v -> nextWall());
        root.setOnLongClickListener(v -> { showApps(); return true; });
        setContentView(root);
    }

    ImageView image() { ImageView i = new ImageView(this); i.setScaleType(ImageView.ScaleType.CENTER_CROP); root.addView(i, -1, -1); return i; }
    LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    void place(View v, int gravity) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, gravity);
        p.setMargins(h / 16, h / 20, h / 16, h / 20);
        root.addView(v, p);
    }
    TextView text(ViewGroup parent, float size) {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(0, h * size);
        t.setShadowLayer(8, 0, 2, 0x99000000);
        parent.addView(t, -2, -2);
        return t;
    }
    void button(ViewGroup parent, String label, View.OnClickListener l) {
        TextView t = text(parent, .045f);
        t.setText(label);
        t.setPadding(h / 24, h / 30, h / 24, h / 30);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0x44FFFFFF); bg.setCornerRadius(h);
        t.setBackground(bg);
        ((LinearLayout.LayoutParams) t.getLayoutParams()).leftMargin = h / 40;
        t.setOnClickListener(l);
    }

    final Runnable tick = new Runnable() {
        public void run() {
            Date now = new Date();
            long ms = now.getTime();
            clock.setText(new SimpleDateFormat(prefs.getBoolean("h12", false) ? "h:mm" : "HH:mm", vi).format(now));
            date.setText(new SimpleDateFormat("EEEE, d MMMM", vi).format(now));
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            boolean night = prefs.getBoolean("night", true) && (hour >= 22 || hour < 6);
            WindowManager.LayoutParams w = getWindow().getAttributes();
            float level = night ? .03f : -1f;
            if (w.screenBrightness != level) { w.screenBrightness = level; getWindow().setAttributes(w); }
            wall.setAlpha(night ? .15f : 1f);
            wallNext.setVisibility(night ? View.GONE : View.VISIBLE);
            if (ms - lastWall > prefs.getInt("minutes", 5) * 60000L) nextWall();
            if (ms - lastWeather > 30 * 60000L) loadWeather();
            if (timerEnd > 0) {
                long left = (timerEnd - SystemClock.elapsedRealtime() + 999) / 1000;
                if (left <= 0) { timerEnd = 0; timerText.setText(""); alarm(); }
                else timerText.setText(String.format(vi, "⏱ %d:%02d  (chạm để hủy)", left / 60, left % 60));
            }
            ui.postDelayed(this, 1000);
        }
    };

    @Override protected void onResume() { super.onResume(); immersive(); ui.removeCallbacks(tick); tick.run(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) immersive(); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); closeApps(); }
    @Override public void onBackPressed() { closeApps(); }
    void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }

    void gradientWall() {
        int[][] c = {{0xFF0F2C4C, 0xFF3A7CA5}, {0xFF2D1B4E, 0xFFB5657A}, {0xFF0B3B36, 0xFF5C9E75}, {0xFF1B1F3B, 0xFF53618F}};
        wall.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR, c[gradient++ % c.length]));
    }

    void nextWall() {
        lastWall = System.currentTimeMillis();
        new Thread(() -> {
            try (InputStream in = open("https://picsum.photos/960/480?random=" + lastWall)) {
                Bitmap bmp = BitmapFactory.decodeStream(in);
                if (bmp == null) return;
                ui.post(() -> {
                    wallNext.setImageBitmap(bmp);
                    wallNext.setAlpha(0f);
                    wallNext.animate().alpha(1f).setDuration(1200).withEndAction(() -> {
                        wall.setImageBitmap(bmp); wallNext.setImageDrawable(null);
                    });
                });
            } catch (Exception e) { ui.post(this::gradientWall); }
        }).start();
    }

    InputStream open(String url) throws IOException {
        URLConnection c = new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        return c.getInputStream();
    }
    String get(String url) throws IOException {
        try (Scanner s = new Scanner(open(url), "UTF-8")) { return s.useDelimiter("\\A").next(); }
    }

    static String sky(int code) {
        if (code == 0) return "☀ Trời quang";
        if (code <= 3) return "⛅ Có mây";
        if (code <= 48) return "🌫 Sương mù";
        if (code <= 67) return "🌧 Mưa";
        if (code <= 77) return "❄ Tuyết";
        if (code <= 82) return "🌦 Mưa rào";
        if (code <= 86) return "❄ Mưa tuyết";
        return "⛈ Dông";
    }

    void loadWeather() {
        lastWeather = System.currentTimeMillis();
        String city = prefs.getString("city", "Bien Hoa");
        new Thread(() -> {
            try {
                JSONObject place = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=vi&name="
                    + URLEncoder.encode(city, "UTF-8"))).getJSONArray("results").getJSONObject(0);
                JSONObject j = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=" + place.getDouble("latitude")
                    + "&longitude=" + place.getDouble("longitude") + "&current_weather=true&timezone=auto&forecast_days=4"
                    + "&daily=weathercode,temperature_2m_max,temperature_2m_min,precipitation_probability_max"));
                JSONObject cur = j.getJSONObject("current_weather"), d = j.getJSONObject("daily");
                String now = sky(cur.getInt("weathercode")) + "  " + Math.round(cur.getDouble("temperature")) + "°";
                StringBuilder next = new StringBuilder(place.getString("name"));
                String[] names = {"Hôm nay", "Ngày mai", "Ngày kia"};
                for (int i = 0; i < 3; i++)
                    next.append('\n').append(names[i]).append("  ")
                        .append(Math.round(d.getJSONArray("temperature_2m_min").getDouble(i))).append("–")
                        .append(Math.round(d.getJSONArray("temperature_2m_max").getDouble(i))).append("°  💧")
                        .append(d.getJSONArray("precipitation_probability_max").optInt(i)).append('%');
                ui.post(() -> { weather.setText(now); forecast.setText(next); });
            } catch (Exception e) {
                ui.post(() -> {
                    lastWeather = System.currentTimeMillis() - 29 * 60000L;
                    weather.setText("Chưa tải được thời tiết");
                });
            }
        }).start();
    }

    void showApps() {
        closeApps();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = getPackageManager().queryIntentActivities(q, 0);
        apps.removeIf(a -> a.activityInfo.packageName.equals(getPackageName()));
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(getPackageManager()));
        GridView grid = new GridView(this);
        grid.setNumColumns(5);
        grid.setBackgroundColor(0xEE101828);
        grid.setPadding(h / 20, h / 20, h / 20, h / 20);
        grid.setVerticalSpacing(h / 16);
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return apps.size() + 1; }
            public Object getItem(int i) { return i; }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup parent) {
                LinearLayout cell = column();
                cell.setGravity(Gravity.CENTER);
                ImageView icon = new ImageView(MainActivity.this);
                cell.addView(icon, h / 6, h / 6);
                TextView name = text(cell, .042f);
                name.setSingleLine(); name.setGravity(Gravity.CENTER);
                if (i == 0) { icon.setImageResource(android.R.drawable.ic_menu_close_clear_cancel); name.setText("Đóng"); }
                else {
                    icon.setImageDrawable(apps.get(i - 1).loadIcon(getPackageManager()));
                    name.setText(apps.get(i - 1).loadLabel(getPackageManager()));
                }
                return cell;
            }
        });
        grid.setOnItemClickListener((p, v, i, id) -> {
            if (i > 0) {
                ResolveInfo a = apps.get(i - 1);
                startActivity(new Intent(q).setClassName(a.activityInfo.packageName, a.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            closeApps();
        });
        drawer = grid;
        root.addView(grid, -1, -1);
    }
    void closeApps() { if (drawer != null) { root.removeView(drawer); drawer = null; } }

    void pickTimer() {
        int[] m = {1, 3, 5, 10, 15, 30, 60};
        String[] labels = new String[m.length];
        for (int i = 0; i < m.length; i++) labels[i] = m[i] + " phút";
        new AlertDialog.Builder(this).setTitle("Hẹn giờ")
            .setItems(labels, (d, i) -> timerEnd = SystemClock.elapsedRealtime() + m[i] * 60000L).show();
    }
    void alarm() {
        Ringtone r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
        if (r != null) r.play();
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Hết giờ!").setPositiveButton("Tắt chuông", null).create();
        d.setOnDismissListener(x -> { if (r != null) r.stop(); });
        d.show();
        ui.postDelayed(d::dismiss, 60000);
    }

    void settings() {
        boolean h12 = prefs.getBoolean("h12", false), night = prefs.getBoolean("night", true);
        int min = prefs.getInt("minutes", 5);
        String[] items = {"Thành phố: " + prefs.getString("city", "Bien Hoa"),
            "Định dạng giờ: " + (h12 ? "12 giờ" : "24 giờ"),
            "Chế độ đêm (22h–6h): " + (night ? "bật" : "tắt"),
            "Đổi hình nền mỗi " + min + " phút",
            "Đặt làm màn hình chính", "Cài đặt Android (Wi-Fi, âm lượng…)"};
        new AlertDialog.Builder(this).setTitle("Cài đặt").setItems(items, (d, i) -> {
            SharedPreferences.Editor e = prefs.edit();
            if (i == 0) askCity();
            if (i == 1) e.putBoolean("h12", !h12);
            if (i == 2) e.putBoolean("night", !night);
            if (i == 3) e.putInt("minutes", min == 1 ? 5 : min == 5 ? 15 : min == 15 ? 60 : 1);
            if (i == 4) startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            if (i == 5) startActivity(new Intent(Settings.ACTION_SETTINGS));
            e.apply();
        }).show();
    }
    void askCity() {
        EditText in = new EditText(this);
        in.setSingleLine();
        in.setText(prefs.getString("city", "Bien Hoa"));
        new AlertDialog.Builder(this).setTitle("Thành phố").setView(in).setPositiveButton("Lưu", (d, w) -> {
            prefs.edit().putString("city", in.getText().toString().trim()).apply();
            lastWeather = 0;
        }).show();
    }
}
