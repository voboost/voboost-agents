package ru.voboost.ui.qinggan;

import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.pateo.material.widgets.QGRadioGroup;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Events;
import ru.voboost.ui.Field;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;

/** Binds editor data into the host Individual layout, retaining its controls and geometry. */
public final class Screen {
    private Screen() {}

    public static View compose(Context context, String language, final String owner, Panel panel) {
        int layout = Resource.id(context, "layout", "activity_individal_edit");
        if (layout == 0) throw new IllegalStateException("oem-individual-editor-layout-missing");
        View content = LayoutInflater.from(context).inflate(layout, null, false);
        content.setLayoutParams(
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        required(content, context, "close_edit");
        TextView title =
                (TextView) required(content, context, "drive_mode_personal_setting_title_tx");
        List<RadioSpec> radios = new ArrayList<>();
        List<ButtonSpec> actions = new ArrayList<>();
        Lang caption = null;
        for (SectionSpec section : panel.sections()) {
            if (caption == null) caption = section.title();
            for (Field field : section.fields()) {
                if (field instanceof RadioSpec) radios.add((RadioSpec) field);
                else if (field instanceof ButtonSpec) actions.add((ButtonSpec) field);
                else throw new IllegalArgumentException("unsupported-editor-field");
            }
        }
        if (radios.size() > 3 || actions.size() > 2)
            throw new IllegalArgumentException("oem-editor-capacity");
        title.setText(caption == null ? "" : caption.resolve(language));
        String[] groupNames = {"rg_steering_wheel", "rg_drive_control", "rg_recycle"};
        String[] labelNames = {"steer_title", "drive_control_title", "recycle_title"};
        QGRadioGroup nativePair = (QGRadioGroup) required(content, context, groupNames[0]);
        final int nativePairWidth = nativePair.getLayoutParams().width;
        final int nativePairCount = nativePair.getChildCount();
        for (int index = 0; index < groupNames.length; index++) {
            QGRadioGroup group = (QGRadioGroup) required(content, context, groupNames[index]);
            if (index >= radios.size()) {
                ((View) group.getParent()).setVisibility(View.GONE);
                continue;
            }
            RadioSpec spec = radios.get(index);
            ((TextView) required(content, context, labelNames[index]))
                    .setText(spec.title() == null ? "" : spec.title().resolve(language));
            if (spec.options().size() == nativePairCount) {
                ViewGroup.LayoutParams params = group.getLayoutParams();
                params.width = nativePairWidth;
                group.setLayoutParams(params);
            }
            Radio.bindHostGroup(language, owner, spec, group);
        }
        String[] actionNames = {"save_settings", "cancel_settings"};
        for (int index = 0; index < actionNames.length; index++) {
            TextView button = (TextView) required(content, context, actionNames[index]);
            if (index >= actions.size()) {
                button.setVisibility(View.GONE);
                continue;
            }
            final ButtonSpec spec = actions.get(index);
            button.setText(spec.label().resolve(language));
            button.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            Events.get().emit(owner, spec.key(), "click");
                        }
                    });
        }
        Theme.apply(content);
        return content;
    }

    private static View required(View root, Context context, String name) {
        int id = Resource.id(context, "id", name);
        View result = id == 0 ? null : root.findViewById(id);
        if (result == null) throw new IllegalStateException("oem-editor-control-missing:" + name);
        return result;
    }

    public static List<String> dismissKeys(Panel panel) {
        List<String> keys = new ArrayList<>();
        for (SectionSpec section : panel.sections()) {
            for (Field field : section.fields()) {
                if (field instanceof ButtonSpec) keys.add(((ButtonSpec) field).key());
            }
        }
        return keys;
    }
}
