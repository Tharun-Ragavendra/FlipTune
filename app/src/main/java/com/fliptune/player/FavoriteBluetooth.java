package com.fliptune.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Local preferred device + connection check. Android 15 exposes no public A2DP connect API. */
final class FavoriteBluetooth {
    static final int REQUEST=31;
    private static final String ADDRESS="favorite_bt_address", NAME="favorite_bt_name";
    private static final String CHANNEL="favorite_bluetooth";
    private static final int ID=25;
    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT<31||c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;
    }
    private static BluetoothAdapter adapter(Context c) {
        BluetoothManager m=c.getSystemService(BluetoothManager.class);return m==null?null:m.getAdapter();
    }
    static String label(Context c){
        String name=Prefs.store(c).getString(NAME,"");
        return name.isEmpty()?"No favorite selected":name+(allowed(c)?" · saved":" · permission needed");
    }
    static void choose(Activity activity,Runnable changed){
        if(!allowed(activity)){
            activity.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},REQUEST);return;
        }
        try {
            BluetoothAdapter a=adapter(activity);
            if(a==null||!a.isEnabled()){
                new AlertDialog.Builder(activity).setTitle("Bluetooth is off").setMessage("Turn Bluetooth on and pair your headphones in Android settings first.")
                    .setPositiveButton("Bluetooth settings",(d,w)->activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                    .setNegativeButton("Cancel",null).show();return;
            }
            List<BluetoothDevice> devices=new ArrayList<>(a.getBondedDevices());
            devices.sort(Comparator.comparing(d->name(d),String.CASE_INSENSITIVE_ORDER));
            List<String> labels=new ArrayList<>();
            for(BluetoothDevice d:devices)labels.add(name(d));
            labels.add("Clear favorite");
            new AlertDialog.Builder(activity).setTitle("Favorite paired device").setItems(labels.toArray(new String[0]),(dialog,i)->{
                if(i==devices.size())Prefs.store(activity).edit().remove(ADDRESS).remove(NAME).apply();
                else {
                    BluetoothDevice d=devices.get(i);
                    Prefs.store(activity).edit().putString(ADDRESS,d.getAddress()).putString(NAME,name(d)).apply();
                }
                activity.getSystemService(NotificationManager.class).cancel(ID);
                changed.run();
            }).setNeutralButton("Pair new device",(d,w)->activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))).show();
        }catch(RuntimeException e){
            new AlertDialog.Builder(activity).setTitle("Bluetooth unavailable").setMessage("Check your Nearby devices permission and Bluetooth settings.").setPositiveButton("OK",null).show();
        }
    }
    private static String name(BluetoothDevice device){
        String name=device.getName();return name==null||name.isEmpty()?"Paired device":name;
    }

    private final Context context;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean playing, closed, queried;
    private String requested="";
    private final Runnable delayed=this::check;
    FavoriteBluetooth(Context c){context=c.getApplicationContext();}
    void playback(boolean active){
        if(closed)return;
        String address=Prefs.store(context).getString(ADDRESS,"");
        boolean enabled=Prefs.store(context).getBoolean("favorite_bt_reminder",true)&&allowed(context)&&!address.isEmpty();
        if(!active||!enabled){
            playing=queried=false;requested="";handler.removeCallbacks(delayed);
            context.getSystemService(NotificationManager.class).cancel(ID);return;
        }
        if(!playing||!address.equals(requested)){
            playing=true;queried=false;requested=address;
            handler.removeCallbacks(delayed);
            // Let Android's own reconnect process finish before checking A2DP.
            handler.postDelayed(delayed,6000);
        }
    }
    void close(){closed=true;handler.removeCallbacksAndMessages(null);context.getSystemService(NotificationManager.class).cancel(ID);}
    private void check(){
        if(closed||!playing||queried||!allowed(context))return;
        queried=true;
        final String address=requested;
        try {
            BluetoothAdapter a=adapter(context);
            if(a==null)return;
            if(!a.isEnabled()){remind(address);return;}
            boolean paired=false;
            for(BluetoothDevice d:a.getBondedDevices())if(address.equals(d.getAddress())){paired=true;break;}
            if(!paired){remind(address);return;}
            a.getProfileProxy(context,new BluetoothProfile.ServiceListener(){
                @Override public void onServiceConnected(int p,BluetoothProfile proxy){
                    try{
                        boolean connected=false;
                        for(BluetoothDevice d:proxy.getConnectedDevices())if(address.equals(d.getAddress())){connected=true;break;}
                        if(!connected)remind(address);
                    }catch(RuntimeException ignored){}
                    finally{try{a.closeProfileProxy(p,proxy);}catch(RuntimeException ignored){}}
                }
                @Override public void onServiceDisconnected(int p){}
            },BluetoothProfile.A2DP);
        }catch(RuntimeException ignored){}
    }
    private void remind(String address){
        if(closed||!playing||!allowed(context)||!address.equals(requested)
            ||!address.equals(Prefs.store(context).getString(ADDRESS,""))
            ||!Prefs.store(context).getBoolean("favorite_bt_reminder",true)
            ||(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED))return;
        NotificationManager nm=context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Favorite headphones",NotificationManager.IMPORTANCE_LOW));
        PendingIntent settings=PendingIntent.getActivity(context,25,new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(ID,new Notification.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_fliptune)
            .setContentTitle("Connect favorite headphones")
            .setContentText(Prefs.store(context).getString(NAME,"Favorite device")+" isn’t connected for music")
            .setContentIntent(settings).setAutoCancel(true).build());
    }
}
