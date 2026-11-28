package com.nuvora.launcher.Activity;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.nuvora.launcher.Adapter.AppDrawerAdapter;
import com.nuvora.launcher.Adapter.HomePagerAdapter;
import com.nuvora.launcher.Model.AppInfo;
import com.nuvora.launcher.Utile.AppDrawerUtils;
import com.nuvora.launcher.databinding.ActivityHomeBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimalist launcher home screen hosting HomeFragment via ViewPager2,
 * a swipe-up app drawer with A-Z index, and a fixed 4-icon bottom dock.
 */
public class HomeActivity extends AppCompatActivity {

    private static final long DRAWER_ANIM_DURATION_MS = 240L;

    private ActivityHomeBinding binding;
    private AppDrawerAdapter appDrawerAdapter;
    private LinearLayoutManager appLayoutManager;
    private final List<AppInfo> allApps = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private boolean isDrawerOpen = false;
    private float downX;
    private float downY;
    private boolean swipeHandled = false;
    private boolean verticalSwipeLocked = false;
    private int touchSlop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
        );
        binding = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        ViewCompat.setOnApplyWindowInsetsListener(binding.homeContent, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        binding.viewPager.setAdapter(new HomePagerAdapter(this));
        setupDockActions();
        setupAppDrawer();
        setupBackNavigation();
        loadAppsAsync();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getRawX();
                downY = ev.getRawY();
                swipeHandled = false;
                verticalSwipeLocked = false;
                if (!isDrawerOpen) {
                    binding.viewPager.setUserInputEnabled(true);
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (!swipeHandled) {
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    if (!verticalSwipeLocked && !isDrawerOpen
                            && Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                        verticalSwipeLocked = true;
                        binding.viewPager.setUserInputEnabled(false);
                        MotionEvent cancelEvent = MotionEvent.obtain(ev);
                        cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
                        binding.viewPager.dispatchTouchEvent(cancelEvent);
                        cancelEvent.recycle();
                    }
                    if (Math.abs(dy) > touchSlop * 2f && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                        if (!isDrawerOpen && dy < 0) {
                            swipeHandled = true;
                            openAppDrawer();
                            return true;
                        } else if (isDrawerOpen && dy > 0 && isAppListAtTop() && !isTouchInsideIndex(ev)) {
                            swipeHandled = true;
                            closeAppDrawer();
                            return true;
                        }
                    }
                }
                if (verticalSwipeLocked && !isDrawerOpen) {
                    return true;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (verticalSwipeLocked) {
                    verticalSwipeLocked = false;
                    if (!isDrawerOpen) {
                        binding.viewPager.setUserInputEnabled(true);
                    }
                }
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private boolean isAppListAtTop() {
        return !binding.rvApps.canScrollVertically(-1);
    }

    private boolean isTouchInsideIndex(MotionEvent ev) {
        return binding.alphabetIndex.isDragging()
                || binding.alphabetIndex.isPointInTouchStrip(ev.getRawX());
    }

    private void setupAppDrawer() {
        appLayoutManager = new LinearLayoutManager(this);
        appDrawerAdapter = new AppDrawerAdapter(this::launchApp);
        binding.rvApps.setLayoutManager(appLayoutManager);
        binding.rvApps.setAdapter(appDrawerAdapter);
        binding.rvApps.setHasFixedSize(true);

        binding.alphabetIndex.setOnLetterSelectedListener(letter -> {
            int pos = AppDrawerUtils.findPositionForLetter(appDrawerAdapter.getCurrentList(), letter);
            if (pos >= 0) {
                appLayoutManager.scrollToPositionWithOffset(pos, 0);
            }
        });

        binding.rvApps.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (!binding.alphabetIndex.isDragging()) {
                    syncAlphabetIndexWithList(dy != 0);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (!binding.alphabetIndex.isDragging()) {
                    binding.alphabetIndex.setScrolling(newState != RecyclerView.SCROLL_STATE_IDLE);
                }
            }
        });

        binding.etSearchApps.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                appDrawerAdapter.submitList(AppDrawerUtils.filterApps(allApps, s.toString()));
                binding.rvApps.post(() -> syncAlphabetIndexWithList(false));
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void syncAlphabetIndexWithList(boolean animateWave) {
        if (!animateWave) {
            return;
        }
        List<AppInfo> currentApps = appDrawerAdapter.getCurrentList();
        if (currentApps.isEmpty()) {
            binding.alphabetIndex.clearActiveLetter();
            return;
        }
        int offset = binding.rvApps.computeVerticalScrollOffset();
        int range = binding.rvApps.computeVerticalScrollRange();
        int extent = binding.rvApps.computeVerticalScrollExtent();
        int maxScroll = range - extent;

        int targetPos;
        if (maxScroll > 0) {
            float progress = Math.max(0f, Math.min(1f, (float) offset / maxScroll));
            targetPos = Math.round(progress * (currentApps.size() - 1));
        } else {
            targetPos = appLayoutManager.findFirstVisibleItemPosition();
            if (targetPos < 0) {
                targetPos = 0;
            }
        }
        if (targetPos >= 0 && targetPos < currentApps.size()) {
            String letter = AppDrawerUtils.getIndexLetter(currentApps.get(targetPos));
            binding.alphabetIndex.setActiveLetter(letter, true);
        }
    }

    private void loadAppsAsync() {
        executor.execute(() -> {
            List<AppInfo> loaded = AppDrawerUtils.loadInstalledApps(this);
            runOnUiThread(() -> {
                allApps.clear();
                allApps.addAll(loaded);
                appDrawerAdapter.submitList(loaded);
                binding.rvApps.post(() -> syncAlphabetIndexWithList(false));
            });
        });
    }

    private void openAppDrawer() {
        if (isDrawerOpen) {
            return;
        }
        isDrawerOpen = true;
        binding.viewPager.setUserInputEnabled(false);

        binding.drawerScrim.animate().cancel();
        binding.appDrawerContainer.animate().cancel();
        binding.viewPager.animate().cancel();

        binding.drawerScrim.setVisibility(View.VISIBLE);
        binding.drawerScrim.animate()
                .alpha(1f)
                .setDuration(DRAWER_ANIM_DURATION_MS)
                .start();

        binding.viewPager.animate()
                .alpha(0f)
                .setDuration(DRAWER_ANIM_DURATION_MS)
                .withEndAction(() -> {
                    if (isDrawerOpen) {
                        binding.viewPager.setVisibility(View.INVISIBLE);
                    }
                })
                .start();

        binding.appDrawerContainer.setVisibility(View.VISIBLE);
        binding.appDrawerContainer.setTranslationY(120f);
        binding.appDrawerContainer.setAlpha(0f);
        binding.appDrawerContainer.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(DRAWER_ANIM_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void closeAppDrawer() {
        if (!isDrawerOpen) {
            return;
        }
        isDrawerOpen = false;
        binding.viewPager.setUserInputEnabled(true);
        hideKeyboard();

        binding.drawerScrim.animate().cancel();
        binding.appDrawerContainer.animate().cancel();
        binding.viewPager.animate().cancel();

        binding.viewPager.setVisibility(View.VISIBLE);
        binding.viewPager.animate()
                .alpha(1f)
                .setDuration(DRAWER_ANIM_DURATION_MS)
                .start();

        binding.drawerScrim.animate()
                .alpha(0f)
                .setDuration(DRAWER_ANIM_DURATION_MS)
                .withEndAction(() -> {
                    if (!isDrawerOpen) {
                        binding.drawerScrim.setVisibility(View.GONE);
                    }
                })
                .start();

        binding.appDrawerContainer.animate()
                .translationY(120f)
                .alpha(0f)
                .setDuration(DRAWER_ANIM_DURATION_MS)
                .withEndAction(() -> {
                    if (!isDrawerOpen) {
                        binding.appDrawerContainer.setVisibility(View.GONE);
                        binding.etSearchApps.setText("");
                        binding.rvApps.scrollToPosition(0);
                    }
                })
                .start();
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isDrawerOpen) {
                    closeAppDrawer();
                }
            }
        });
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.etSearchApps.getWindowToken(), 0);
        }
        binding.etSearchApps.clearFocus();
    }

    private void launchApp(AppInfo app) {
        Intent launchIntent = getPackageManager().getLaunchIntentForPackage(app.getPackageName());
        if (launchIntent != null) {
            launchIntent(launchIntent);
        } else {
            Toast.makeText(this, "App not available", Toast.LENGTH_SHORT).show();
        }
    }

    private void setupDockActions() {
        binding.btnPhone.setOnClickListener(v ->
                launchIntent(new Intent(Intent.ACTION_DIAL)));

        binding.btnMessages.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_APP_MESSAGING);
            launchIntent(intent);
        });

        binding.btnChrome.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"));
            launchIntent(intent);
        });

        binding.btnPhotos.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_APP_GALLERY);
            launchIntent(intent);
        });
    }

    private void launchIntent(Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "App not available", Toast.LENGTH_SHORT).show();
        }
    }
}
