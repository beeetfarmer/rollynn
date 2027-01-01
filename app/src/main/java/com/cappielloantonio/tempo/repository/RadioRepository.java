package com.cappielloantonio.tempo.repository;

import androidx.annotation.NonNull;
import androidx.lifecycle.MutableLiveData;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.subsonic.base.ApiResponse;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStations;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class RadioRepository {
    /** The server's stations, empty if it has none. Null means the request failed; nothing is emitted before the answer. */
    public MutableLiveData<List<InternetRadioStation>> getInternetRadioStations() {
        MutableLiveData<List<InternetRadioStation>> radioStation = new MutableLiveData<>();

        App.getSubsonicClientInstance(false)
                .getInternetRadioClient()
                .getInternetRadioStations()
                .enqueue(new Callback<ApiResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                        if (!response.isSuccessful() || response.body() == null || !"ok".equals(response.body().getSubsonicResponse().getStatus())) {
                            radioStation.setValue(null);
                            return;
                        }
                        InternetRadioStations stations = response.body().getSubsonicResponse().getInternetRadioStations();
                        radioStation.setValue(stations != null && stations.getInternetRadioStations() != null ? stations.getInternetRadioStations() : new ArrayList<>());
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                        radioStation.setValue(null);
                    }
                });

        return radioStation;
    }

        public Call<ApiResponse> createInternetRadioStation(String name, String streamURL, String homepageURL) {
        return App.getSubsonicClientInstance(false)
                .getInternetRadioClient()
                .createInternetRadioStation(streamURL, name, homepageURL);
    }

    public Call<ApiResponse> updateInternetRadioStation(String id, String name, String streamURL, String homepageURL) {
        return App.getSubsonicClientInstance(false)
                .getInternetRadioClient()
                .updateInternetRadioStation(id, streamURL, name, homepageURL);
    }

    public Call<ApiResponse> deleteInternetRadioStation(String id) {
        return App.getSubsonicClientInstance(false)
                .getInternetRadioClient()
                .deleteInternetRadioStation(id);
    }

}
