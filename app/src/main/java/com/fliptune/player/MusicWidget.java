package com.fliptune.player;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaController;
import android.widget.RemoteViews;
import android.widget.Toast;

public final class MusicWidget extends AppWidgetProvider {
    private static final String ACTION = "com.fliptune.player.CONTROL";
    static void refresh(Context c) {
        AppWidgetManager am = AppWidgetManager.getInstance(c);
        int[] ids = am.getAppWidgetIds(new ComponentName(c, MusicWidget.class));
        if (ids.length == 0) return;
        MediaController mc = Media.active(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.music_widget);
        v.setTextViewText(R.id.widget_title, Media.title(mc));
        v.setTextViewText(R.id.widget_artist, Media.artist(mc));
        v.setTextViewText(R.id.widget_play, Media.playing(mc) ? "Ⅱ" : "▶");
        v.setTextViewText(R.id.widget_timer, Prefs.minutes(c) == 0 ? "∞" : Prefs.label(c));
        v.setOnClickPendingIntent(R.id.widget_prev, control(c, "prev", 11));
        v.setOnClickPendingIntent(R.id.widget_play, control(c, "play", 12));
        v.setOnClickPendingIntent(R.id.widget_next, control(c, "next", 13));
        v.setOnClickPendingIntent(R.id.widget_title, open(c, PlayerActivity.class, 14));
        v.setOnClickPendingIntent(R.id.widget_artist, open(c, PlayerActivity.class, 14));
        v.setOnClickPendingIntent(R.id.widget_timer, open(c, MainActivity.class, 15));
        am.updateAppWidget(ids, v);
    }
    static PendingIntent open(Context c, Class<?> activity, int id) {
        return PendingIntent.getActivity(c,id,new Intent(c,activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static PendingIntent control(Context c, String op, int id) {
        return PendingIntent.getBroadcast(c,id,new Intent(c,MusicWidget.class).setAction(ACTION).putExtra("op",op),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c); }
    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c,i);
        if (ACTION.equals(i.getAction())) {
            if (!Media.control(c,i.getStringExtra("op")))
                Toast.makeText(c,"Start a music app and enable FlipTune music access",Toast.LENGTH_SHORT).show();
            refresh(c);
        }
    }
}
