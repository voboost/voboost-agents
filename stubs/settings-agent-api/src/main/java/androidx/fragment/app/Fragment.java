package androidx.fragment.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

/**
 * Compile-only API surface resolved from the Settings process at runtime.
 *
 * IMPORTANT: return types and method signatures MUST match the OEM
 * androidx.fragment.app.Fragment (Setting 6.0.3) exactly. A mismatch in
 * the return descriptor of getActivity() (Activity vs FragmentActivity)
 * causes a linkage error at runtime because DEX method identity includes
 * the return type.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 *   public final FragmentActivity getActivity()  — line 466
 *   public final FragmentActivity requireActivity()  — line 474
 *   public View onCreateView(LayoutInflater, ViewGroup, Bundle)  — line ~1180
 *   public void onDestroyView()
 */
public class Fragment {
    public Fragment() {}

    public View onCreateView(
            LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return null;
    }

    public void onDestroyView() {}

    /**
     * Standard androidx.fragment.app.Fragment lifecycle (identical descriptor
     * in the OEM copy) — used by tab fragments to start/stop follow loops.
     */
    public void onResume() {}

    public void onPause() {}

    /**
     * Saved-state identity carrier (confirmed in the OEM 6.0.3 DEX:
     * FragmentState saves arguments; DrivePreferenceFragment reads
     * {@code getArguments()} in onCreate and factories call
     * {@code setArguments(Bundle)} on new instances).
     */
    public void setArguments(Bundle arguments) {}

    public Bundle getArguments() {
        return null;
    }

    /**
     * Returns the FragmentActivity this fragment is currently associated with.
     * OEM return type is androidx.fragment.app.FragmentActivity, NOT android.app.Activity.
     */
    public final FragmentActivity getActivity() {
        return null;
    }

    /**
     * Throws IllegalStateException if no activity is associated.
     * OEM return type is FragmentActivity.
     */
    public final FragmentActivity requireActivity() {
        return null;
    }
}
