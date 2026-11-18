package com.qinggan.app.launcher.fragment;

import java.util.ArrayList;
import java.util.List;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.qinggan.mainlauncher.widget.CardContainer;

/** Exact reflected HOME lifecycle/field surface from the live A9 Launcher. */
public class HomeCardFragment {
    private View mRootView;
    private List<CardContainer> mScreenUpCardContainers = new ArrayList<>();
    private boolean mEditMode;

    public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        return mRootView;
    }

    public void changeAccount() {}

    public void updateTheme() {}

    public void onLocaleChanged() {}

    public void doScreenLift(int state) {}

    private void startCardEdit(CardContainer card) {
        mEditMode = true;
    }

    private void endCardEdit() {
        mEditMode = false;
    }

    public void onDestroyView() {
        mRootView = null;
        mScreenUpCardContainers.clear();
    }
}
