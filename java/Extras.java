package com.cardash.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.graphics.*;
import android.location.*;
import android.media.MediaMetadata;
import android.media.session.*;
import android.media.session.MediaController;
import android.os.*;
import android.view.*;
import android.widget.*;

public final class Extras {
    static float kmh, trip;
    static long start, lap, total;
    static int state; // 0 idle, 1 armed, 2 running, 3 done
    static Location last;
    static boolean gps;

    static final LocationListener GPS = new LocationListener() {
        public void onLocationChanged(Location l) {
            if (!l.hasSpeed()) return;
            float v = l.getSpeed() * 3.6f;
            if (last != null) {
                long t0 = last.getElapsedRealtimeNanos() / 1000000, t = l.getElapsedRealtimeNanos() / 1000000;
                if (v > 3 && l.getAccuracy() < 25) trip += last.distanceTo(l) / 1000;
                if (state == 1 && kmh < 1 && v >= 1) { start = t0; state = 2; }
                if (state == 2) {
                    if (lap == 0 && v >= 60) lap = t0 + (long) ((60 - kmh) / (v - kmh) * (t - t0)) - start;
                    if (v >= 100) { total = t0 + (long) ((100 - kmh) / (v - kmh) * (t - t0)) - start; state = 3; }
                }
            }
            kmh = v;
            last = l;
        }
        public void onStatusChanged(String p, int s, Bundle b) {}
        public void onProviderEnabled(String p) {}
        public void onProviderDisabled(String p) {}
    };

    public static void attach(final Activity a) {
        a.getWindow().getDecorView().post(new Runnable() { public void run() { setUp(a); } });
    }

    static View find(Activity a, String id) {
        return a.findViewById(a.getResources().getIdentifier(id, "id", a.getPackageName()));
    }

    static void setUp(final Activity a) {
        final FrameLayout root = a.findViewById(android.R.id.content);
        View sport = find(a, "sport");
        if (sport != null) sport.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { full(root, new Dial(a)); }
        });
        View apps = find(a, "toggle");
        if (apps != null) apps.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { drawer(a, root); }
        });
        if (root.findViewWithTag("extras") != null) return;

        final Road road = new Road(a);
        root.addView(road, new FrameLayout.LayoutParams(1, 1));

        final Button info = button(a, "");
        info.setTag("extras");
        root.addView(info, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        info.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fuel(a); } });

        Button off = button(a, "Screen off");
        root.addView(off, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT));
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // Dims to minimum with a black cover. Tap to wake.
                brightness(a, 0f);
                View black = new View(a);
                black.setBackgroundColor(Color.BLACK);
                full(root, black);
                black.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View b) { brightness(a, -1f); root.removeView(b); }
                });
            }
        });

        Button aod = button(a, "Clock");
        root.addView(aod, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        aod.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TextClock c = new TextClock(a);
                c.setFormat12Hour("h:mm\nEEE, d MMM");
                c.setFormat24Hour("HH:mm\nEEE, d MMM");
                c.setTextSize(56);
                c.setTextColor(Color.LTGRAY);
                c.setGravity(Gravity.CENTER);
                c.setBackgroundColor(Color.BLACK);
                full(root, c);
                c.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View x) { root.removeView(x); }
                });
            }
        });

        final TextView plate = new TextView(a);
        plate.setTextColor(Color.BLACK);
        plate.setBackgroundColor(Color.WHITE);
        plate.setPadding(10, 2, 10, 2);
        plate.setTextSize(13);
        root.addView(plate, new FrameLayout.LayoutParams(-2, -2));
        final SharedPreferences s = a.getSharedPreferences("extras", 0);
        plate.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy, x0, y0;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); dx = v.getX() - x0; dy = v.getY() - y0; }
                else if (e.getAction() == MotionEvent.ACTION_MOVE) { v.setX(e.getRawX() + dx); v.setY(e.getRawY() + dy); }
                else if (e.getAction() == MotionEvent.ACTION_UP) {
                    View car = find(a, "car");
                    if (Math.abs(e.getRawX() - x0) + Math.abs(e.getRawY() - y0) < 15) editPlate(a);
                    else if (car != null) {
                        int[] c = new int[2], o = new int[2];
                        car.getLocationInWindow(c); root.getLocationInWindow(o);
                        s.edit().putFloat("px", (v.getX() - c[0] + o[0]) / car.getWidth())
                            .putFloat("py", (v.getY() - c[1] + o[1]) / car.getHeight()).apply();
                    }
                }
                return true;
            }
        });

        new Runnable() {
            public void run() {
                if (a.isDestroyed()) return;
                if (!gps && a.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == 0) {
                    LocationManager lm = (LocationManager) a.getApplicationContext().getSystemService(Context.LOCATION_SERVICE);
                    try { lm.requestLocationUpdates("gps", 200, 0, GPS); gps = true; } catch (Exception e) {}
                }
                float avg = a.getSharedPreferences("extras", 0).getFloat("avg", 0);
                info.setText(String.format("%.0f km/h  |  Trip %.1f km  |  %s", kmh, trip,
                        avg > 0 ? String.format("%.1f km/L", avg) : "Set fuel"));
                View car = find(a, "car");
                Rect r = new Rect();
                boolean show = kmh >= 1 && car != null && car.isShown() && car.getGlobalVisibleRect(r);
                road.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show) {
                    int[] o = new int[2];
                    root.getLocationInWindow(o);
                    road.setX(r.left - o[0]);
                    road.setY(r.bottom - o[1] - r.height() / 4);
                    ViewGroup.LayoutParams p = road.getLayoutParams();
                    if (p.width != r.width()) { p.width = r.width(); p.height = r.height() / 4; road.requestLayout(); }
                }
                int[] o = new int[2], c = new int[2];
                root.getLocationInWindow(o);
                if (car != null && car.isShown()) {
                    car.getLocationInWindow(c);
                    plate.setVisibility(View.VISIBLE);
                    plate.setText(s.getString("plate", "ADD PLATE"));
                    if (!plate.isPressed()) {
                        plate.setX(c[0] - o[0] + s.getFloat("px", 0.2f) * car.getWidth());
                        plate.setY(c[1] - o[1] + s.getFloat("py", 0.7f) * car.getHeight());
                    }
                } else plate.setVisibility(View.GONE);
                View map = find(a, "map_card"), sp = find(a, "sport");
                if (map != null && map.isShown()) {
                    map.getLocationInWindow(c);
                    float y = c[1] - o[1] + off.getHeight() * 1.5f;
                    off.setLayoutParams(new FrameLayout.LayoutParams(-2, -2));
                    off.setX(c[0] - o[0] - off.getWidth() - 8);
                    off.setY(y);
                    if (sp != null) {
                        sp.getLocationInWindow(c);
                        aod.setLayoutParams(new FrameLayout.LayoutParams(-2, -2));
                        aod.setX(c[0] - o[0]);
                        aod.setY(y);
                    }
                }
                maps(a, root);
                music(a);
                root.postDelayed(this, 500);
            }
        }.run();
    }

    static Button button(Context c, String s) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(0x99000000);
        return b;
    }

    static void full(FrameLayout root, View v) {
        v.setClickable(true);
        v.setKeepScreenOn(true);
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        v.setFocusableInTouchMode(true);
        v.requestFocus();
        v.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View w, int key, KeyEvent e) {
                if (key != KeyEvent.KEYCODE_BACK) return false;
                if (e.getAction() == KeyEvent.ACTION_UP) { root.removeView(w); brightness((Activity) w.getContext(), -1f); }
                return true;
            }
        });
    }

    static void editPlate(final Activity a) {
        final EditText t = new EditText(a);
        new AlertDialog.Builder(a).setTitle("Number plate").setView(t).setNegativeButton("Cancel", null)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    a.getSharedPreferences("extras", 0).edit().putString("plate", t.getText().toString()).apply();
                }
            }).show();
    }

    // Tap the map card: open the chosen map app. Hold: choose another (e.g. DiPlay).
    static void maps(final Activity a, final FrameLayout root) {
        View open = find(a, "map_open");
        if (open != null) open.setVisibility(View.GONE);
        View.OnClickListener go = new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = a.getPackageManager().getLaunchIntentForPackage(
                    a.getSharedPreferences("extras", 0).getString("map", "com.google.android.apps.maps"));
                if (i != null) a.startActivity(i); else pickMap(a);
            }
        };
        View.OnLongClickListener pick = new View.OnLongClickListener() {
            public boolean onLongClick(View v) { pickMap(a); return true; }
        };
        for (String id : new String[] {"map_card", "map_host", "map_empty"}) {
            View v = find(a, id);
            if (v != null) { v.setOnClickListener(go); v.setOnLongClickListener(pick); }
        }
    }

    static void pickMap(final Activity a) {
        final java.util.List<ResolveInfo> l = a.getPackageManager().queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        CharSequence[] names = new CharSequence[l.size()];
        for (int i = 0; i < names.length; i++) names[i] = l.get(i).loadLabel(a.getPackageManager());
        new AlertDialog.Builder(a).setTitle("Map app").setItems(names, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                a.getSharedPreferences("extras", 0).edit().putString("map", l.get(w).activityInfo.packageName).apply();
            }
        }).show();
    }

    // Now playing from any app with a media session (needs notification access).
    static void music(Activity a) {
        MediaController m = null;
        try {
            for (MediaController c : ((MediaSessionManager) a.getSystemService(Context.MEDIA_SESSION_SERVICE))
                    .getActiveSessions(new ComponentName(a.getPackageName(), "com.cardash.launcher.MediaAccessService"))) {
                if (m == null) m = c;
                if (c.getPlaybackState() != null && c.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) { m = c; break; }
            }
        } catch (SecurityException e) {}
        View choice = find(a, "music_choice"), controls = find(a, "music_controls");
        if (m == null || m.getMetadata() == null || choice == null || controls == null) return;
        choice.setVisibility(View.GONE);
        controls.setVisibility(View.VISIBLE);
        MediaMetadata d = m.getMetadata();
        set(a, "track", d.getText(MediaMetadata.METADATA_KEY_TITLE));
        set(a, "artist", d.getText(MediaMetadata.METADATA_KEY_ARTIST));
        final MediaController now = m;
        View.OnClickListener k = new View.OnClickListener() {
            public void onClick(View v) {
                MediaController.TransportControls t = now.getTransportControls();
                if (v == find((Activity) v.getContext(), "prev")) t.skipToPrevious();
                else if (v == find((Activity) v.getContext(), "next")) t.skipToNext();
                else if (now.getPlaybackState() != null && now.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) t.pause();
                else t.play();
            }
        };
        for (String id : new String[] {"prev", "play", "next"}) {
            View v = find(a, id);
            if (v != null) v.setOnClickListener(k);
        }
    }

    static void set(Activity a, String id, CharSequence text) {
        View v = find(a, id);
        if (v instanceof TextView) ((TextView) v).setText(text);
    }

    static void brightness(Activity a, float b) {
        WindowManager.LayoutParams p = a.getWindow().getAttributes();
        p.screenBrightness = b;
        a.getWindow().setAttributes(p);
    }

    static void fuel(final Activity a) {
        final SharedPreferences s = a.getSharedPreferences("extras", 0);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText odo = new EditText(a), litres = new EditText(a);
        odo.setHint("Odometer now (km)");
        litres.setHint("Litres to fill tank full");
        odo.setInputType(8194);
        litres.setInputType(8194);
        box.addView(odo);
        box.addView(litres);
        new AlertDialog.Builder(a).setTitle("Full-tank fill").setView(box).setNegativeButton("Cancel", null)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try {
                        float now = Float.parseFloat(odo.getText().toString()), l = Float.parseFloat(litres.getText().toString());
                        float before = s.getFloat("odo", 0);
                        SharedPreferences.Editor e = s.edit().putFloat("odo", now);
                        if (before > 0 && now > before && l > 0) e.putFloat("avg", (now - before) / l);
                        e.apply();
                    } catch (NumberFormatException x) {}
                }
            }).show();
    }

    static void drawer(final Activity a, final FrameLayout root) {
        final FrameLayout page = new FrameLayout(a);
        page.setBackgroundColor(0xF2000000);
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        GridLayout grid = new GridLayout(a);
        grid.setOrientation(GridLayout.VERTICAL);
        grid.setRowCount(2);
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (final ResolveInfo i : a.getPackageManager().queryIntentActivities(q, 0)) {
            Button b = button(a, i.loadLabel(a.getPackageManager()).toString());
            b.setBackgroundColor(0);
            b.setMaxLines(1);
            android.graphics.drawable.Drawable icon = i.loadIcon(a.getPackageManager());
            int size = (int) (64 * a.getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            b.setCompoundDrawables(null, icon, null, null);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    root.removeView(page);
                    a.startActivity(new Intent(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .setClassName(i.activityInfo.packageName, i.activityInfo.name));
                }
            });
            grid.addView(b, new ViewGroup.LayoutParams(root.getWidth() / 5, root.getHeight() * 2 / 5));
        }
        scroll.addView(grid);
        page.addView(scroll, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        Button close = button(a, "✕");
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { root.removeView(page); } });
        page.addView(close, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT));
        full(root, page);
    }

    static final class Road extends View {
        final Paint p = new Paint();
        float move;
        long before;
        Road(Context c) { super(c); }
        protected void onDraw(Canvas c) {
            long now = SystemClock.uptimeMillis();
            float w = getWidth(), h = getHeight(), step = w / 5;
            move = (move + Math.min(now - before, 100) * (0.05f + kmh / 200)) % step;
            before = now;
            p.setColor(0x99FFFFFF);
            for (float x = -move; x < w; x += step) c.drawRect(x, h * 0.75f, x + step / 2, h * 0.8f, p);
            postInvalidateDelayed(50);
        }
    }

    static final class Dial extends View {
        final Paint p = new Paint(1);
        Dial(Context c) { super(c); }
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (e.getX() > getWidth() * 0.85f && e.getY() < getHeight() * 0.2f) ((ViewGroup) getParent()).removeView(this);
                else { state = 1; lap = total = 0; }
            }
            return true;
        }
        void text(Canvas c, String s, float x, float y, float size) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            p.setTextSize(size);
            c.drawText(s, x, y, p);
        }
        protected void onDraw(Canvas c) {
            c.drawColor(Color.BLACK);
            p.setTextAlign(Paint.Align.CENTER);
            float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * 0.85f;
            RectF arc = new RectF(x - r, y - r, x + r, y + r);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.08f);
            p.setColor(Color.DKGRAY);
            c.drawArc(arc, 135, 270, false, p);
            p.setColor(Color.RED);
            c.drawArc(arc, 135, 270 * Math.min(kmh / 100, 1), false, p);
            long ms = state == 2 ? SystemClock.elapsedRealtime() - start : total;
            text(c, (int) kmh + " km/h", x, y - r * 0.3f, r * 0.2f);
            text(c, String.format("%.1f s", ms / 1000f), x, y + r * 0.1f, r * 0.35f);
            if (lap > 0) text(c, String.format("0-60: %.1f s", lap / 1000f), x, y + r * 0.35f, r * 0.13f);
            text(c, state == 1 ? "Ready" : state == 2 ? "" : "TAP TO GO", x, y + r * 0.65f, r * 0.13f);
            text(c, "✕", getWidth() * 0.93f, getHeight() * 0.1f, r * 0.15f);
            postInvalidateDelayed(100);
        }
    }
}
