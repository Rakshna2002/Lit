package app.auraline.android;

import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.graphics.Bitmap;
import java.util.List;

/** Reads metadata published by the current player after notification access is granted. */
public final class MediaListener extends NotificationListenerService {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable update=new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this,900); }
    };

    @Override public void onListenerConnected() { handler.post(update); }
    @Override public void onListenerDisconnected() { handler.removeCallbacks(update); }
    @Override public void onDestroy() { handler.removeCallbacks(update); super.onDestroy(); }

    private void refresh() {
        try {
            MediaSessionManager manager=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
            List<MediaController> sessions=manager.getActiveSessions(new ComponentName(this,MediaListener.class));
            MediaController selected=null;
            for (MediaController session:sessions) {
                PlaybackState state=session.getPlaybackState();
                if (state!=null && state.getState()==PlaybackState.STATE_PLAYING) { selected=session; break; }
            }
            if (selected==null && !sessions.isEmpty()) selected=sessions.get(0);
            if (selected==null) return;
            MediaMetadata metadata=selected.getMetadata();
            if (metadata==null) return;
            String title=metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
            String artist=metadata.getString(MediaMetadata.METADATA_KEY_ARTIST);
            TrackState.title=title==null||title.isEmpty()?"System audio":title;
            TrackState.artist=artist==null||artist.isEmpty()?"Lit":artist;
            Bitmap art=metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art==null) art=metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art!=TrackState.art) {
                TrackState.art=art;
                TrackState.accent=TrackState.fromArt(art);
                TrackState.backdrop=TrackState.background(TrackState.accent);
            }
            TrackState.duration=metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
            PlaybackState state=selected.getPlaybackState();
            if (state!=null) {
                TrackState.position=state.getPosition();
                TrackState.speed=state.getState()==PlaybackState.STATE_PLAYING?state.getPlaybackSpeed():0;
                TrackState.updatedAt=SystemClock.elapsedRealtime();
            }
        } catch (SecurityException ignored) { }
    }
}
