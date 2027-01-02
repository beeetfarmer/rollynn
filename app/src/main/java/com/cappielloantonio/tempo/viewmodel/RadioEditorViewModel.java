package com.cappielloantonio.tempo.viewmodel;

import android.app.Application;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.repository.RadioRepository;
import com.cappielloantonio.tempo.subsonic.base.ApiResponse;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation;

import java.io.IOException;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class RadioEditorViewModel extends AndroidViewModel {
    private static final String TAG = "RadioEditorViewModel";

    private final RadioRepository radioRepository;
    private InternetRadioStation toEdit;
    private boolean waiting;
    
    private final MutableLiveData<Boolean> isSuccess = new MutableLiveData<>(false);
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();

    public RadioEditorViewModel(@NonNull Application application) {
        super(application);
        radioRepository = new RadioRepository();
    }


    public LiveData<Boolean> getIsSuccess() { return isSuccess; }
    public LiveData<String> getErrorMessage() { return errorMessage; }
    
    /** Whether a save or delete is still to be answered. */
    public boolean isWaiting() { return waiting; }

    public void clearError() {
        errorMessage.setValue(null);
    }

    public InternetRadioStation getRadioToEdit() {
        return toEdit;
    }

    public void setRadioToEdit(InternetRadioStation internetRadioStation) {
        this.toEdit = internetRadioStation;
    }

    public void createRadio(String name, String streamURL, String homepageURL) {
        send(radioRepository.createInternetRadioStation(name, streamURL, homepageURL));
    }

    public void updateRadio(String name, String streamURL, String homepageURL) {
        send(radioRepository.updateInternetRadioStation(toEdit.getId(), name, streamURL, homepageURL));
    }

    public void deleteRadio() {
        send(radioRepository.deleteInternetRadioStation(toEdit.getId()));
    }

    /** Always ends in either success or an error message, as the editor can't be closed before then. */
    private void send(Call<ApiResponse> request) {
        errorMessage.setValue(null);
        isSuccess.setValue(false);

        waiting = true;
        request.enqueue(new Callback<ApiResponse>() {
            @Override
            public void onResponse(@NonNull Call<ApiResponse> call, @NonNull Response<ApiResponse> response) {
                waiting = false;
                // Handle HTTP 501 (Not Implemented) from Navidrome
                if (response.code() == 501) {
                    errorMessage.setValue(getApplication().getString(R.string.radio_dialog_not_supported_snackbar));
                } else if (!response.isSuccessful() || response.body() == null) {
                    errorMessage.setValue("HTTP error: " + response.code());
                } else if ("ok".equals(response.body().subsonicResponse.getStatus())) {
                    isSuccess.setValue(true);
                } else {
                    handleFailedResponse(response.body());
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiResponse> call, @NonNull Throwable t) {
                waiting = false;
                errorMessage.setValue("Network error: " + t.getMessage());
            }
        });
    }

    private void handleFailedResponse(ApiResponse apiResponse) {
        String errorMsg = "Unknown server error";
        
        if (apiResponse.subsonicResponse.getError() != null) {
            errorMsg = apiResponse.subsonicResponse.getError().getMessage();
            
            if ("Not implemented".equals(errorMsg)) {
                errorMsg = getApplication().getString((R.string.radio_dialog_not_supported_snackbar));
            }
        }
        
        errorMessage.setValue(errorMsg);
    }
}