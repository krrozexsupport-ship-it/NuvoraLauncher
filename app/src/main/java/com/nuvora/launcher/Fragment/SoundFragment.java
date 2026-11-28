package com.nuvora.launcher.Fragment;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.nuvora.launcher.R;
import com.nuvora.launcher.Service.MediaNotificationListenerService;
import com.nuvora.launcher.databinding.FragmentSoundBinding;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Right-side ViewPager2 fragment featuring a live MediaSession-backed vinyl turntable
 * using ic_disk and ic_stik, real-time track metadata, album artwork, and transport controls.
 */
public class SoundFragment extends Fragment {

    private static final float STICK_OFF_ANGLE = -32f;
    private static final float STICK_ON_ANGLE = 10f;
    private static final long STICK_ANIM_MS = 220L;
    private static final long DISK_SPIN_MS = 7500L;
    private static final long TRACK_END_THRESHOLD_MS = 1500L;

    private FragmentSoundBinding binding;
    private AudioManager audioManager;
    private MediaSessionManager mediaSessionManager;
    private ComponentName listenerComponent;
    private ObjectAnimator diskAnimator;
    private final ExecutorService artExecutor = Executors.newSingleThreadExecutor();

    @Nullable
    private MediaController activeController;
    private boolean sessionsListenerRegistered = false;

    private boolean isNeedleOnRing = false;
    private boolean wasSessionPlaying = false;
    private boolean autoNextTriggeredForTrack = false;
    private long currentTrackDurationMs = 0L;
    private String lastArtUriString;

    private float downX;
    private float downY;
    private float startRotation;
    private boolean movedBeyondSlop;
    private int touchSlop;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChangedListener =
            this::onActiveSessionsUpdated;

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(@Nullable MediaMetadata metadata) {
            autoNextTriggeredForTrack = false;
            updateUiFromController(activeController, true);
        }

        @Override
        public void onPlaybackStateChanged(@Nullable PlaybackState state) {
            handleAutoNextIfTrackFinished(state);
            updateUiFromController(activeController, true);
        }

        @Override
        public void onSessionDestroyed() {
            detachActiveController();
            refreshActiveSessions();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSoundBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        mediaSessionManager = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        listenerComponent = new ComponentName(context, MediaNotificationListenerService.class);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        setupDiskAnimator();
        setupStickPivotAndTouch();
        setupTransportButtons();
    }

    private void setupDiskAnimator() {
        diskAnimator = ObjectAnimator.ofFloat(binding.ivDisk, View.ROTATION, 0f, 360f);
        diskAnimator.setDuration(DISK_SPIN_MS);
        diskAnimator.setRepeatCount(ObjectAnimator.INFINITE);
        diskAnimator.setInterpolator(new LinearInterpolator());
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupStickPivotAndTouch() {
        binding.ivStick.post(() -> {
            if (binding == null) {
                return;
            }
            binding.ivStick.setPivotX(binding.ivStick.getWidth() * 0.78f);
            binding.ivStick.setPivotY(binding.ivStick.getHeight() * 0.12f);
            binding.ivStick.setRotation(isNeedleOnRing ? STICK_ON_ANGLE : STICK_OFF_ANGLE);
        });

        binding.turntableContainer.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startRotation = binding.ivStick.getRotation();
                    movedBeyondSlop = false;
                    binding.ivStick.animate().cancel();
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    if (!movedBeyondSlop && Math.hypot(dx, dy) > touchSlop) {
                        movedBeyondSlop = true;
                    }
                    if (movedBeyondSlop) {
                        float deltaDeg = (-dx * 0.35f) - (dy * 0.25f);
                        float clamped = Math.max(STICK_OFF_ANGLE,
                                Math.min(STICK_ON_ANGLE, startRotation + deltaDeg));
                        binding.ivStick.setRotation(clamped);
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    boolean newState;
                    if (!movedBeyondSlop) {
                        newState = !isNeedleOnRing;
                    } else {
                        float midAngle = (STICK_OFF_ANGLE + STICK_ON_ANGLE) / 2f;
                        newState = binding.ivStick.getRotation() >= midAngle;
                    }
                    setTurntableState(newState, true, true);
                    return true;
            }
            return false;
        });
    }

    private void setupTransportButtons() {

        binding.btnEnableMediaAccess.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            startActivity(intent);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshMediaSessionAccessAndState();
    }

    @Override
    public void onPause() {
        super.onPause();
        unregisterSessionsListener();
        detachActiveController();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        unregisterSessionsListener();
        detachActiveController();
        if (diskAnimator != null) {
            diskAnimator.cancel();
            diskAnimator = null;
        }
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        artExecutor.shutdownNow();
    }

    private void refreshMediaSessionAccessAndState() {
        if (binding == null) {
            return;
        }
        boolean hasAccess = MediaNotificationListenerService.isNotificationAccessEnabled(requireContext());
        if (!hasAccess) {
            unregisterSessionsListener();
            detachActiveController();
            showPermissionRequiredState();
            return;
        }

        binding.btnEnableMediaAccess.setVisibility(View.GONE);
        registerSessionsListener();
        refreshActiveSessions();
    }

    private void registerSessionsListener() {
        if (sessionsListenerRegistered || mediaSessionManager == null) {
            return;
        }
        try {
            mediaSessionManager.addOnActiveSessionsChangedListener(
                    sessionsChangedListener, listenerComponent);
            sessionsListenerRegistered = true;
        } catch (SecurityException ignored) {
            showPermissionRequiredState();
        }
    }

    private void unregisterSessionsListener() {
        if (!sessionsListenerRegistered || mediaSessionManager == null) {
            return;
        }
        try {
            mediaSessionManager.removeOnActiveSessionsChangedListener(sessionsChangedListener);
        } catch (Exception ignored) {
        }
        sessionsListenerRegistered = false;
    }

    private void refreshActiveSessions() {
        if (mediaSessionManager == null) {
            return;
        }
        try {
            List<MediaController> controllers = mediaSessionManager.getActiveSessions(listenerComponent);
            onActiveSessionsUpdated(controllers);
        } catch (SecurityException ignored) {
            showPermissionRequiredState();
        }
    }

    private void onActiveSessionsUpdated(@Nullable List<MediaController> controllers) {
        if (binding == null) {
            return;
        }
        MediaController selected = pickBestController(controllers);
        if (selected == activeController) {
            updateUiFromController(activeController, true);
            return;
        }
        detachActiveController();
        if (selected != null) {
            activeController = selected;
            activeController.registerCallback(controllerCallback);
        }
        updateUiFromController(activeController, false);
    }

    @Nullable
    private MediaController pickBestController(@Nullable List<MediaController> controllers) {
        if (controllers == null || controllers.isEmpty()) {
            return null;
        }
        MediaController pausedFallback = null;
        for (MediaController controller : controllers) {
            PlaybackState state = controller.getPlaybackState();
            int stateCode = state != null ? state.getState() : PlaybackState.STATE_NONE;
            if (stateCode == PlaybackState.STATE_PLAYING || stateCode == PlaybackState.STATE_BUFFERING) {
                return controller;
            }
            if (pausedFallback == null && controller.getMetadata() != null) {
                pausedFallback = controller;
            }
        }
        return pausedFallback != null ? pausedFallback : controllers.get(0);
    }

    private void detachActiveController() {
        if (activeController != null) {
            try {
                activeController.unregisterCallback(controllerCallback);
            } catch (Exception ignored) {
            }
            activeController = null;
        }
    }

    private void handleAutoNextIfTrackFinished(@Nullable PlaybackState state) {
        if (state == null || activeController == null) {
            return;
        }
        int code = state.getState();
        if (code == PlaybackState.STATE_PLAYING) {
            wasSessionPlaying = true;
            autoNextTriggeredForTrack = false;
            return;
        }
        boolean endedState = (code == PlaybackState.STATE_STOPPED || code == PlaybackState.STATE_PAUSED);
        long position = state.getPosition();
        if (wasSessionPlaying && !autoNextTriggeredForTrack && isNeedleOnRing
                && endedState && currentTrackDurationMs > 0L
                && position >= currentTrackDurationMs - TRACK_END_THRESHOLD_MS) {
            autoNextTriggeredForTrack = true;
            wasSessionPlaying = false;
            activeController.getTransportControls().skipToNext();
            activeController.getTransportControls().play();
        }
    }

    private void updateUiFromController(@Nullable MediaController controller, boolean animate) {
        if (binding == null) {
            return;
        }
        if (controller == null) {
            showIdleState(animate);
            return;
        }

        MediaMetadata metadata = controller.getMetadata();
        PlaybackState state = controller.getPlaybackState();
        int stateCode = state != null ? state.getState() : PlaybackState.STATE_NONE;
        boolean isPlaying = stateCode == PlaybackState.STATE_PLAYING
                || stateCode == PlaybackState.STATE_BUFFERING;

        currentTrackDurationMs = metadata != null
                ? metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
                : 0L;

        String title = getMetadataString(metadata,
                MediaMetadata.METADATA_KEY_DISPLAY_TITLE,
                MediaMetadata.METADATA_KEY_TITLE);
        String artist = getMetadataString(metadata,
                MediaMetadata.METADATA_KEY_ARTIST,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST);

        if (TextUtils.isEmpty(title) && stateCode == PlaybackState.STATE_NONE) {
            showIdleState(animate);
            return;
        }

        binding.btnEnableMediaAccess.setVisibility(View.GONE);

        String appName = resolveAppLabel(controller.getPackageName());
        if (!TextUtils.isEmpty(appName)) {
            binding.tvPlayerName.setText(appName.toUpperCase(Locale.ENGLISH));
            binding.tvPlayerName.setVisibility(View.VISIBLE);
        } else {
            binding.tvPlayerName.setVisibility(View.GONE);
        }

        binding.tvTrackTitle.setText(!TextUtils.isEmpty(title) ? title : appName);
        if (!TextUtils.isEmpty(artist)) {
            binding.tvTrackArtist.setText(artist);
            binding.tvTrackArtist.setVisibility(View.VISIBLE);
        } else {
            binding.tvTrackArtist.setVisibility(View.GONE);
        }

        binding.tvPlaybackState.setText(isPlaying ? "Playing" : "Paused");
        binding.tvPlaybackState.setVisibility(View.VISIBLE);

        updateAlbumArtwork(metadata);
        setTurntableState(isPlaying, false, animate);
    }

    private void showPermissionRequiredState() {
        if (binding == null) {
            return;
        }
        binding.tvPlayerName.setVisibility(View.GONE);
        binding.tvTrackTitle.setText("Media access needed");
        binding.tvTrackArtist.setText("Allow notification access to show live music");
        binding.tvTrackArtist.setVisibility(View.VISIBLE);
        binding.tvPlaybackState.setVisibility(View.GONE);
//        binding.mediaControlsRow.setVisibility(View.GONE);
//        binding.ivAlbumArt.setVisibility(View.GONE);
        binding.btnEnableMediaAccess.setVisibility(View.VISIBLE);
        setTurntableState(false, false, false);
    }

    private void showIdleState(boolean animate) {
        if (binding == null) {
            return;
        }
        lastArtUriString = null;
        binding.tvPlayerName.setVisibility(View.GONE);
        binding.tvTrackTitle.setText("No music playing");
        binding.tvTrackArtist.setVisibility(View.GONE);
        binding.tvPlaybackState.setVisibility(View.GONE);
//        binding.mediaControlsRow.setVisibility(View.GONE);
//        binding.ivAlbumArt.setVisibility(View.GONE);
        setTurntableState(false, false, animate);
    }

    private void updateAlbumArtwork(@Nullable MediaMetadata metadata) {
        if (metadata == null || binding == null) {
            lastArtUriString = null;
            if (binding != null) {
//                binding.ivAlbumArt.setVisibility(View.GONE);
            }
            return;
        }

        Bitmap bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (bitmap == null) {
            bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        }
        if (bitmap == null) {
            bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        }
        if (bitmap != null) {
            lastArtUriString = null;
//            binding.ivAlbumArt.setImageBitmap(bitmap);
//            binding.ivAlbumArt.setVisibility(View.VISIBLE);
            return;
        }

        String uriString = getMetadataString(metadata,
                MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
                MediaMetadata.METADATA_KEY_ART_URI);
        if (TextUtils.isEmpty(uriString)) {
            lastArtUriString = null;
//            binding.ivAlbumArt.setVisibility(View.GONE);
            return;
        }
        if (uriString.equals(lastArtUriString)) {
            return;
        }
        lastArtUriString = uriString;
        Context appContext = requireContext().getApplicationContext();
        artExecutor.execute(() -> {
            Bitmap loaded = null;
            try (InputStream is = appContext.getContentResolver().openInputStream(Uri.parse(uriString))) {
                if (is != null) {
                    loaded = BitmapFactory.decodeStream(is);
                }
            } catch (Exception ignored) {
            }
            Bitmap finalBitmap = loaded;
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    if (binding == null || !uriString.equals(lastArtUriString)) {
                        return;
                    }
                    if (finalBitmap != null) {
//                        binding.ivAlbumArt.setImageBitmap(finalBitmap);
//                        binding.ivAlbumArt.setVisibility(View.VISIBLE);
                    } else {
//                        binding.ivAlbumArt.setVisibility(View.GONE);
                    }
                });
            }
        });
    }

    @Nullable
    private String getMetadataString(@Nullable MediaMetadata metadata, String primaryKey, String fallbackKey) {
        if (metadata == null) {
            return null;
        }
        String value = metadata.getString(primaryKey);
        if (TextUtils.isEmpty(value) && fallbackKey != null) {
            value = metadata.getString(fallbackKey);
        }
        return value;
    }

    private String resolveAppLabel(@NonNull String packageName) {
        try {
            PackageManager pm = requireContext().getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            CharSequence label = pm.getApplicationLabel(info);
            return label != null ? label.toString() : packageName;
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }

    private void setTurntableState(boolean onRing, boolean triggerPlayback, boolean animate) {
        if (binding == null) {
            return;
        }
        isNeedleOnRing = onRing;
        float targetAngle = onRing ? STICK_ON_ANGLE : STICK_OFF_ANGLE;

        binding.ivStick.animate().cancel();
        if (animate) {
            binding.ivStick.animate()
                    .rotation(targetAngle)
                    .setDuration(STICK_ANIM_MS)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } else {
            binding.ivStick.setRotation(targetAngle);
        }

        if (diskAnimator != null) {
            if (onRing) {
                if (!diskAnimator.isStarted()) {
                    diskAnimator.start();
                } else if (diskAnimator.isPaused()) {
                    diskAnimator.resume();
                }
            } else if (diskAnimator.isRunning()) {
                diskAnimator.pause();
            }
        }

//        binding.btnPlayPause.setImageResource(onRing ? R.drawable.ic_media_pause : R.drawable.ic_media_play);

        if (triggerPlayback) {
            if (onRing) {
                playActiveMedia();
            } else {
                pauseActiveMedia();
            }
        }
    }

    private void playActiveMedia() {
        if (activeController != null) {
            activeController.getTransportControls().play();
        } else if (audioManager != null && !audioManager.isMusicActive()) {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
        }
    }

    private void pauseActiveMedia() {
        if (activeController != null) {
            activeController.getTransportControls().pause();
        } else if (audioManager != null && audioManager.isMusicActive()) {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
        }
    }

    private void dispatchMediaKey(int keyCode) {
        if (audioManager == null) {
            return;
        }
        long eventTime = SystemClock.uptimeMillis();
        audioManager.dispatchMediaKeyEvent(
                new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0));
        audioManager.dispatchMediaKeyEvent(
                new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0));
    }
}
