package ru.voboost.ui.qinggan;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import androidx.fragment.app.Fragment;

import ru.voboost.ui.Mount;

/**
 * Tab-page fragment for one ui[] mount. The view is composed by the family
 * {@link Composer} from the latest mount state; the stock activity keeps the
 * fragment instance across tab switches (add/hide), so live mount updates are
 * applied in place by {@link #rerender()}.
 */
public final class PanelFragment extends Fragment {

    private static final String ARG_SURFACE = "voboost.surface";
    private static final String ARG_TAB = "voboost.tab";

    private final String surface;
    private final String tabTag;
    private View page;

    /** Identity-bearing constructor used by the live click path. */
    public PanelFragment(String surface, String tabTag) {
        this.surface = surface;
        this.tabTag = tabTag;
        // The identity must live in ARGUMENTS, not only in these fields:
        // the OEM/FragmentFactory restore path rebuilds this class through
        // the no-arg constructor, and androidx saves and restores ARGUMENTS
        // only — constructor fields die with the old instance. Without this
        // a saved-state restored fragment is identityless (compose fails
        // closed), so persist before the fragment is added to a manager.
        setArguments(toRestorableArguments());
    }

    /**
     * Public no-arg constructor for OEM FragmentFactory restoration. Identity
     * is rebuilt from saved arguments ({@link #toRestorableArguments()});
     * without this constructor the OEM factory raises InstantiationException
     * on saved-state restore.
     */
    public PanelFragment() {
        this.surface = null;
        this.tabTag = null;
    }

    @Override
    public View onCreateView(
            LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        if (getActivity() == null) return null;
        View content = compose();
        if (content == null) return null;
        page = wrap(content);
        return page;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        page = null;
    }

    /** Restorable identity bundle persisted by the OEM FragmentState path. */
    /** Identity for mount lookup: constructor fields first, restored arguments second. */
    private String surfaceFor() {
        if (surface != null) return surface;
        return getArguments() == null ? null : getArguments().getString(ARG_SURFACE);
    }

    private String tabFor() {
        if (tabTag != null) return tabTag;
        return getArguments() == null ? null : getArguments().getString(ARG_TAB);
    }

    Bundle toRestorableArguments() {
        Bundle arguments = new Bundle();
        arguments.putString(ARG_SURFACE, surface);
        arguments.putString(ARG_TAB, tabTag);
        return arguments;
    }

    /** Test accessors covering both the live and the restored identity. */
    String surfaceForTest() {
        return surfaceFor();
    }

    String tabForTest() {
        return tabFor();
    }

    /** Current page view for the executor theme pass; null when detached. */
    View currentPage() {
        return page;
    }

    /** Rebuilds the page content in place after a mount/state change. */
    void rerender() {
        if (!(page instanceof ScrollView)) return;
        ScrollView scroll = (ScrollView) page;
        Mount mount = QingganExecutor.mountFor(surfaceFor(), tabFor());
        if (mount == null || mount.panel() == null || getActivity() == null) return;
        if (scroll.getChildCount() == 1
                && Composer.refresh(
                        scroll.getChildAt(0),
                        QingganExecutor.effectiveLanguage(),
                        mount.owner(),
                        mount.panel())) return;
        View composed = compose();
        if (composed == null) return;
        scroll.removeAllViews();
        scroll.addView(composed);
    }

    private View compose() {
        if (getActivity() == null) return null;
        Mount mount = QingganExecutor.mountFor(surfaceFor(), tabFor());
        if (mount == null || mount.panel() == null) return null;
        return Composer.compose(
                getActivity(), QingganExecutor.effectiveLanguage(), mount.owner(), mount.panel());
    }

    private static View wrap(View content) {
        ScrollView scroll = new ScrollView(content.getContext());
        scroll.setLayoutParams(
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scroll.addView(content);
        return scroll;
    }
}
