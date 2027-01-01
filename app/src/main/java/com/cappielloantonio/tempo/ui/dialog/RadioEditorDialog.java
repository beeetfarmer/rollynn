package com.cappielloantonio.tempo.ui.dialog;

import android.app.Dialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.DialogRadioEditorBinding;
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.viewmodel.RadioEditorViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Objects;

public class RadioEditorDialog extends DialogFragment {
    /** The fragment result sent once the server has saved or deleted a station. */
    public static final String SAVED = "radio_editor_saved";

    private DialogRadioEditorBinding bind;
    private RadioEditorViewModel radioEditorViewModel;

    private String radioName;
    private String radioStreamURL;
    private String radioHomepageURL;

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        bind = DialogRadioEditorBinding.inflate(getLayoutInflater());
        radioEditorViewModel = new ViewModelProvider(this).get(RadioEditorViewModel.class);

        setParameterInfo(savedInstanceState == null);
        setupObservers();

        return new MaterialAlertDialogBuilder(requireContext())
                .setView(bind.getRoot())
                .setTitle(R.string.radio_editor_dialog_title)
                .setPositiveButton(R.string.radio_editor_dialog_positive_button, null)
                .setNeutralButton(R.string.radio_editor_dialog_neutral_button, null)
                .setNegativeButton(R.string.radio_editor_dialog_negative_button, (dialog, id) -> {
                    dialog.cancel();
                })
                .create();
    }

    private void setupObservers() {
        radioEditorViewModel.getIsSuccess().observe(this, isSuccess -> {
            if (isSuccess != null && isSuccess) {
                Toast.makeText(requireContext(),
                    radioEditorViewModel.getRadioToEdit() == null ?
                            App.getContext().getString(R.string.radio_editor_dialog_added) : App.getContext().getString(R.string.radio_editor_dialog_updated),
                    Toast.LENGTH_SHORT).show();
                dismissDialog();
            }
        });
        radioEditorViewModel.getErrorMessage().observe(this, error -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
                setButtonsEnabled(true);
                radioEditorViewModel.clearError();
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();

        // Set here rather than on the builder, whose buttons close the dialog before the server answers.
        AlertDialog dialog = (AlertDialog) requireDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> delete());
        setButtonsEnabled(!radioEditorViewModel.isWaiting());
    }

    private void save() {
        if (!validateInput()) return;
        setButtonsEnabled(false);
        String homepage = radioHomepageURL.isEmpty() ? null : radioHomepageURL;
        if (radioEditorViewModel.getRadioToEdit() == null) {
            radioEditorViewModel.createRadio(radioName, radioStreamURL, homepage);
        } else {
            radioEditorViewModel.updateRadio(radioName, radioStreamURL, homepage);
        }
    }

    private void delete() {
        if (radioEditorViewModel.getRadioToEdit() == null) {
            dismiss();
            return;
        }
        setButtonsEnabled(false);
        radioEditorViewModel.deleteRadio();
    }

    /** Closing is off too while waiting, or the result would be missed. */
    private void setButtonsEnabled(boolean enabled) {
        setCancelable(enabled);
        AlertDialog dialog = (AlertDialog) requireDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(enabled);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(enabled);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(enabled);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    /** Fields restored after a recreation keep what was typed. */
    private void setParameterInfo(boolean fillFields) {
        if (getArguments() != null && getArguments().getParcelable(Constants.INTERNET_RADIO_STATION_OBJECT) != null) {
            InternetRadioStation toEdit = requireArguments().getParcelable(Constants.INTERNET_RADIO_STATION_OBJECT);
            radioEditorViewModel.setRadioToEdit(toEdit);
            if (!fillFields) return;

            bind.internetRadioStationNameTextView.setText(toEdit.getName());
            bind.internetRadioStationStreamUrlTextView.setText(toEdit.getStreamUrl());
            bind.internetRadioStationHomepageUrlTextView.setText(toEdit.getHomePageUrl());
        }
    }

    private boolean validateInput() {
        radioName = Objects.requireNonNull(bind.internetRadioStationNameTextView.getText()).toString().trim();
        radioStreamURL = Objects.requireNonNull(bind.internetRadioStationStreamUrlTextView.getText()).toString().trim();
        radioHomepageURL = Objects.requireNonNull(bind.internetRadioStationHomepageUrlTextView.getText()).toString().trim();
        if (TextUtils.isEmpty(radioName)) {
            bind.internetRadioStationNameTextView.setError(getString(R.string.error_required));
            return false;
        }
        if (TextUtils.isEmpty(radioStreamURL)) {
            bind.internetRadioStationStreamUrlTextView.setError(getString(R.string.error_required));
            return false;
        }
        return true;
    }

    private void dismissDialog() {
        getParentFragmentManager().setFragmentResult(SAVED, Bundle.EMPTY);
        dismiss();
    }
}