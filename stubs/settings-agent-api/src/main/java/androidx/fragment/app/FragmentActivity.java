package androidx.fragment.app;

import android.app.Activity;

/**
 * Compile-only stub for androidx.fragment.app.FragmentActivity.
 *
 * This type is needed because the OEM Fragment.getActivity() returns
 * FragmentActivity (not android.app.Activity). Code that calls
 * fragment.getActivity() and passes the result to a method expecting
 * FragmentActivity must compile against this type.
 *
 * FragmentActivity extends Activity in the real AndroidX library.
 * We declare the inheritance so that code using getActivity() where
 * an Activity is expected still compiles (Activity compatibility is
 * preserved by the extends clause).
 *
 * This stub is compile-only: it is never included in any production DEX.
 * At runtime the real FragmentActivity from the Settings process is used.
 */
public class FragmentActivity extends Activity {
}
