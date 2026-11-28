package com.nuvora.launcher.Fragment;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.nuvora.launcher.databinding.FragmentHomeBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class HomeFragment extends Fragment {

    private FragmentHomeBinding binding;

    private final SimpleDateFormat hourFormat = new SimpleDateFormat("h", Locale.ENGLISH);
    private final SimpleDateFormat minuteFormat = new SimpleDateFormat("mm", Locale.ENGLISH);
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("d MMMM", Locale.ENGLISH);
    private final SimpleDateFormat dayFormat = new SimpleDateFormat("EEE", Locale.ENGLISH);

    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClockAndDate();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        updateClockAndDate();
    }

    @Override
    public void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        requireContext().registerReceiver(timeReceiver, filter);
        updateClockAndDate();
    }

    @Override
    public void onStop() {
        super.onStop();
        requireContext().unregisterReceiver(timeReceiver);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void updateClockAndDate() {
        if (binding == null) {
            return;
        }
        Date now = new Date();
        binding.tvHour.setText(hourFormat.format(now));
        binding.tvMinute.setText(minuteFormat.format(now));
        binding.tvDate.setText(dateFormat.format(now).toUpperCase(Locale.ENGLISH));
        binding.tvDay.setText(dayFormat.format(now).toUpperCase(Locale.ENGLISH));
    }
}
