package ru.voboost.ui.qinggan;

import android.content.Context;
import android.view.View;

import ru.voboost.ui.Events;

/**
 * Button role: the owning OEM action button, resolved structurally and
 * symbolically from the host package by {@link OemActionStyle} (remediation
 * 2026-10-04 R18). The owning style supplies typography, colors and the
 * background as defStyleRes; the layout params are the style's own size
 * contract (content-adaptive width) with the owning row's start margin.
 * Click emits Events{owner, key, "click"}.
 */
final class Button {
    private Button() {}

    static View compose(
            Context context, String language, String owner, ru.voboost.ui.ButtonSpec spec) {
        return compose(context, language, owner, spec, OemActionStyle.resolve(context));
    }

    static View compose(
            Context context,
            String language,
            String owner,
            ru.voboost.ui.ButtonSpec spec,
            OemActionStyle.Action action) {
        ActionButton button = new ActionButton(context, action.styleId);
        android.widget.LinearLayout.LayoutParams params =
                new android.widget.LinearLayout.LayoutParams(action.actionParams);
        params.width = android.widget.LinearLayout.LayoutParams.WRAP_CONTENT;
        params.height = android.widget.LinearLayout.LayoutParams.WRAP_CONTENT;
        button.setLayoutParams(params);
        if (action.actionParams.width > 0) {
            int minimum =
                    Math.max(
                            action.actionParams.width,
                            Math.max(button.getMinimumWidth(), button.getMinWidth()));
            button.setMinimumWidth(minimum);
            button.setMinWidth(minimum);
        }
        fitContent(button, ComponentSpacing.BUTTON_HEIGHT);
        refresh(button, language, spec);
        // The OEM sets textAllCaps=false on every Button it declares
        // (fragment_system.xml); the owning style does not restate it.
        button.setAllCaps(false);
        // Skin pass marker: the owning style's background by name, re-resolved
        // on theme change like the other name-based surfaces.
        Theme.skinBackground(button, "btn_common_selector");
        Theme.skinTextStates(button, "btn_text_common_selector");
        button.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        if ("settings".equals(owner)) Composer.captureAction(view);
                        Events.get().emit(owner, spec.key(), "click");
                    }
                });
        return button;
    }

    static void refresh(ActionButton button, String language, ru.voboost.ui.ButtonSpec spec) {
        button.setText(spec.label().resolve(language));
        button.setBusyText(spec.busyText());
        button.setBusy(spec.busy());
    }

    /** Keep the measured caption while the host's Wi-Fi search view owns busy rendering. */
    static final class ActionButton extends android.widget.Button {
        private OemActionProgress progress;
        private android.view.ViewGroup progressParent;
        private boolean busy;
        private boolean busyText;
        private int iconStart;
        private int[] originalPadding;

        ActionButton(Context context, int styleId) {
            super(context, null, 0, styleId);
        }

        void setBusyText(boolean value) {
            if (busyText == value) return;
            busyText = value;
            if (busy) {
                stopProgress();
                updateProgress();
            }
        }

        void setBusy(boolean value) {
            if (busy == value) return;
            busy = value;
            setEnabled(!value);
            try {
                if (busy) updateProgress();
                else stopProgress();
            } catch (RuntimeException failure) {
                busy = false;
                setEnabled(true);
                stopProgress();
                throw failure;
            } finally {
                invalidate();
            }
        }

        void updateProgress() {
            if (!busy) return;
            try {
                bindProgress();
            } catch (RuntimeException failure) {
                busy = false;
                setEnabled(true);
                stopProgress();
                invalidate();
                throw failure;
            }
        }

        private void bindProgress() {
            if (progress == null) progress = OemActionProgress.resolve(getContext());
            if (busyText && originalPadding == null) {
                int[] insets = OemActionProgress.textInsets(getContext());
                originalPadding =
                        new int[] {
                            getPaddingStart(), getPaddingTop(), getPaddingEnd(), getPaddingBottom()
                        };
                iconStart = insets[0];
                setPaddingRelative(
                        iconStart + progress.width + iconStart,
                        getPaddingTop(),
                        insets[1],
                        getPaddingBottom());
            }
            progress.updateTheme();
            if (isAttachedToWindow() && progressParent == null) {
                if (!(getParent() instanceof android.view.ViewGroup)) {
                    throw new IllegalStateException("oem-action-progress-parent-missing");
                }
                progressParent = (android.view.ViewGroup) getParent();
                progressParent.getOverlay().add(progress.view);
                layoutProgress();
                progress.start();
            }
        }

        private void layoutProgress() {
            if (progress == null || progressParent == null) return;
            int left = getLeft() + (getWidth() - progress.width) / 2;
            if (busyText)
                left =
                        getLeft()
                                + (getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                                        ? getWidth() - iconStart - progress.width
                                        : iconStart);
            int top = getTop() + (getHeight() - progress.height) / 2;
            progress.view.layout(left, top, left + progress.width, top + progress.height);
        }

        private void stopProgress() {
            if (originalPadding != null) {
                setPaddingRelative(
                        originalPadding[0],
                        originalPadding[1],
                        originalPadding[2],
                        originalPadding[3]);
                originalPadding = null;
            }
            if (progress == null) return;
            try {
                progress.stop();
            } finally {
                if (progressParent != null) progressParent.getOverlay().remove(progress.view);
                progressParent = null;
                progress = null;
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            layoutProgress();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (busy) updateProgress();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopProgress();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            if (!busy || busyText) super.onDraw(canvas);
        }
    }

    /** Native text layout supplies width and wrapped height within the parent's available bounds. */
    static void fitContent(android.widget.Button button, int minimumHeight) {
        button.setPadding(
                ComponentSpacing.BUTTON_HORIZONTAL_PADDING,
                button.getPaddingTop(),
                ComponentSpacing.BUTTON_HORIZONTAL_PADDING,
                button.getPaddingBottom());
        button.setMinimumHeight(minimumHeight);
        button.setMinHeight(minimumHeight);
        button.setSingleLine(false);
        button.setHorizontallyScrolling(false);
        button.setEllipsize(null);
    }
}
