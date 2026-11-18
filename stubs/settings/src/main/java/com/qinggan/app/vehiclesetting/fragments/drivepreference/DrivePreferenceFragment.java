package com.qinggan.app.vehiclesetting.fragments.drivepreference;

import android.content.Context;

import androidx.fragment.app.Fragment;

import com.qinggan.app.vehiclesetting.databinding.FragmentDrivePreferenceBinding;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stub of the Drv preference fragment the stock Outing entry lives on.
 *
 * <p>Exposes exactly the reflected surface the Outing settings capability pins
 * through {@code VehicleDriveOutingPolicySettingsProfile.resolve}: the public
 * instance {@link #startEditIndividual()}, an inherited-but-overridden
 * {@link #getContext()} and the {@code binding} field of the exact binding
 * type.
 */
public class DrivePreferenceFragment extends Fragment {

    /** Host-observable counter for OEM original executions. */
    private static final AtomicInteger START_EDIT_CALLS = new AtomicInteger();

    public static int startEditIndividualCalls() {
        return START_EDIT_CALLS.get();
    }

    /** The binding field shape the capability reads through. */
    final FragmentDrivePreferenceBinding binding;

    /** Detached context so the editor dialog boundary finds a host Context. */
    private Context context;

    public DrivePreferenceFragment() {
        this(new DrivePreferenceData(4));
    }

    public DrivePreferenceFragment(DrivePreferenceData driveData) {
        this.binding = new FragmentDrivePreferenceBinding(driveData);
    }

    /** Optional host context for tests and detached fragment use. */
    public void attachContext(Context context) {
        this.context = context;
    }

    @Override
    public Context getContext() {
        return context;
    }

    /** Real OEM seam: the stock individual-editor entry the agent replaces. */
    public void startEditIndividual() {
        START_EDIT_CALLS.incrementAndGet();
        // Decompiled 6.0.3 shape: startActivity(IndividualEditActivity) plus
        // a user-schedule tracking call — the route the review-tail A3 runtime
        // must leave stock (the agent screen-shell never goes through it).
        if (context != null) {
            context.startActivity(
                    new android.content.Intent(context, IndividualEditActivity.class));
        }
        System.out.println("[DrivePreferenceFragment] startEditIndividual");
    }
}
