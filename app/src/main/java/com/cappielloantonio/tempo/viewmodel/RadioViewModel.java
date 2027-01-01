package com.cappielloantonio.tempo.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.cappielloantonio.tempo.repository.RadioRepository;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation;

import java.util.Collections;
import java.util.List;

public class RadioViewModel extends AndroidViewModel {
    private final RadioRepository radioRepository;

    private final MutableLiveData<List<InternetRadioStation>> internetRadioStations = new MutableLiveData<>(null);

    public RadioViewModel(@NonNull Application application) {
        super(application);

        radioRepository = new RadioRepository();
    }

    public LiveData<List<InternetRadioStation>> getInternetRadioStations(LifecycleOwner owner) {
        refreshInternetRadioStations(owner);
        return internetRadioStations;
    }

    public void refreshInternetRadioStations(LifecycleOwner owner) {
        radioRepository.getInternetRadioStations().observe(owner, stations -> {
            // A failed refresh keeps the stations already showing.
            if (stations != null) internetRadioStations.setValue(stations);
            else if (internetRadioStations.getValue() == null) internetRadioStations.setValue(Collections.emptyList());
        });
    }
}
