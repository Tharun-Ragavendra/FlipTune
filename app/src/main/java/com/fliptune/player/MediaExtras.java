package com.fliptune.player;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.Rating;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

final class MediaExtras {
    private static final String FAVORITES="favorite_tracks_v1";
    static String key(MediaController c) {
        if(c==null||c.getMetadata()==null||"No music playing".equals(Media.title(c)))return null;
        String id=c.getMetadata().getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        return c.getPackageName()+"|"+((id==null||id.isEmpty())?Media.title(c)+"|"+Media.artist(c):id);
    }
    private static JSONObject favorites(Context context) {
        try{return new JSONObject(Prefs.store(context).getString(FAVORITES,"{}"));}
        catch(Exception e){return new JSONObject();}
    }
    static boolean favorite(Context context,MediaController c){
        String k=key(c);return k!=null&&favorites(context).has(k);
    }
    static String toggleFavorite(Context context,MediaController c) {
        String k=key(c);if(k==null)return "No active track";
        JSONObject list=favorites(context);
        boolean add=!list.has(k);
        try {
            if(add)list.put(k,Media.title(c)+" — "+Media.artist(c));
            else list.remove(k);
            Prefs.store(context).edit().putString(FAVORITES,list.toString()).apply();
        }catch(Exception e){return "Couldn't save favorite";}
        boolean sent=false;
        try {
            PlaybackState s=c.getPlaybackState();
            if(c.getRatingType()==Rating.RATING_HEART&&s!=null&&
                (s.getActions()&PlaybackState.ACTION_SET_RATING)!=0){
                c.getTransportControls().setRating(Rating.newHeartRating(add));
                sent=true;
            }
            if(!sent&&s!=null){
                for(PlaybackState.CustomAction a:s.getCustomActions()){
                    String name=String.valueOf(a.getName()).toLowerCase(Locale.ROOT).trim();
                    boolean explicitAdd=name.equals("add to liked songs")||name.equals("add to favorites")||
                        name.equals("like song")||name.equals("save to library");
                    boolean explicitRemove=name.equals("remove from liked songs")||name.equals("remove from favorites")||
                        name.equals("unlike song")||name.equals("remove from library");
                    if((add&&explicitAdd)||(!add&&explicitRemove)){
                        c.getTransportControls().sendCustomAction(a,null);sent=true;break;
                    }
                }
            }
        }catch(RuntimeException ignored){}
        return add?(sent?"Saved • request sent":"Saved in FlipTune"):(sent?"Removed • request sent":"Favorite removed");
    }
    static String[] favoriteNames(Context context){
        JSONObject list=favorites(context);List<String> items=new ArrayList<>();
        for(Iterator<String> it=list.keys();it.hasNext();)items.add(list.optString(it.next()));
        java.util.Collections.sort(items,String.CASE_INSENSITIVE_ORDER);
        return items.toArray(new String[0]);
    }
    static long duration(MediaController c){
        MediaMetadata m=c==null?null:c.getMetadata();
        return m==null?0:m.getLong(MediaMetadata.METADATA_KEY_DURATION);
    }
    static long position(MediaController c){
        PlaybackState s=c==null?null:c.getPlaybackState();
        if(s==null||s.getPosition()<0)return -1;
        long p=s.getPosition();
        if(s.getState()==PlaybackState.STATE_PLAYING&&s.getLastPositionUpdateTime()>0)
            p+=(long)((SystemClock.elapsedRealtime()-s.getLastPositionUpdateTime())*Math.max(0,s.getPlaybackSpeed()));
        long d=duration(c);
        return d>0?Math.min(d,Math.max(0,p)):Math.max(0,p);
    }
    private static PlaybackState.CustomAction repeatAction(MediaController c){
        PlaybackState s=c==null?null:c.getPlaybackState();
        if(s==null)return null;
        for(PlaybackState.CustomAction a:s.getCustomActions()){
            String action=(a.getAction()+" "+a.getName()).toLowerCase(Locale.ROOT);
            if(action.contains("repeat")&&!action.contains("shuffle"))return a;
        }
        return null;
    }

    static final class Repeat {
        private String localKey;
        private long lastSeek;
        private String requestKey;
        private long requestAt;
        boolean hasLocal(){return localKey!=null;}
        boolean localActive(MediaController c){String k=key(c);return k!=null&&k.equals(localKey);}
        boolean requested(MediaController c){String k=key(c);return k!=null&&k.equals(requestKey)&&SystemClock.elapsedRealtime()-requestAt<2000;}
        String toggle(MediaController c){
            String k=key(c);
            if(k==null)return "No active track";
            if(k.equals(localKey)){localKey=null;return "Repeat off";}
            PlaybackState.CustomAction action=repeatAction(c);
            if(action!=null){
                try{
                    c.getTransportControls().sendCustomAction(action,null);
                    requestKey=k;requestAt=SystemClock.elapsedRealtime();
                    return "Repeat sent to player";
                }catch(RuntimeException ignored){}
            }
            PlaybackState s=c.getPlaybackState();
            if(s==null||(s.getActions()&PlaybackState.ACTION_SEEK_TO)==0||duration(c)<3000||position(c)<0)
                return "Repeat unavailable";
            localKey=k;lastSeek=0;return "Repeat 1 • in FlipTune";
        }
        void tick(MediaController c){
            if(localKey==null)return;
            if(!localActive(c)){localKey=null;return;}
            PlaybackState s=c.getPlaybackState();
            long d=duration(c),p=position(c),now=SystemClock.elapsedRealtime();
            if(s==null||s.getState()!=PlaybackState.STATE_PLAYING||
                    (s.getActions()&PlaybackState.ACTION_SEEK_TO)==0||d<3000||p<0||now-lastSeek<1500)return;
            if(d-p<=350&&d-p>=0){
                try{c.getTransportControls().seekTo(0);lastSeek=now;}
                catch(RuntimeException e){localKey=null;}
            }
        }
    }
}
