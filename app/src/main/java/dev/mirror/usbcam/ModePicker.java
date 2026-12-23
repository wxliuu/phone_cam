package dev.mirror.usbcam;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import com.serenegiant.usb.Size;
import java.util.ArrayList;
import java.util.List;

/** 仅在主线程使用。每次改变上一级选项时，按同一份相机能力列表重建下一级。 */
final class ModePicker implements AdapterView.OnItemSelectedListener {
    interface Listener { void apply(Size requested); }

    private final Activity owner;
    private final List<Size> modes;
    private final Spinner format, resolution, rate;
    private final List<Size> formats = new ArrayList<>();
    private final List<Size> resolutions = new ArrayList<>();
    private final List<Size> rates = new ArrayList<>();
    private Size selected;
    final AlertDialog dialog;

    ModePicker(Activity owner, List<Size> modes, Size current, boolean automatic, Listener listener) {
        this.owner = owner;
        this.modes = modes;
        this.selected = current;
        View panel = owner.getLayoutInflater().inflate(R.layout.quality, null);
        format = panel.findViewById(R.id.pick_format);
        resolution = panel.findViewById(R.id.pick_resolution);
        rate = panel.findViewById(R.id.pick_fps);
        TextView status = panel.findViewById(R.id.mode_status);
        status.setText(owner.getString(R.string.mode_status,
                owner.getString(automatic ? R.string.auto_mode : R.string.manual_mode),
                PreviewModes.describe(current)));
        List<String> labels = new ArrayList<>();
        int position = 0;
        for (Size mode : modes) {
            if (labels.contains(PreviewModes.format(mode))) continue;
            if (mode.type == current.type) position = labels.size();
            formats.add(mode);
            labels.add(PreviewModes.format(mode));
        }
        fill(format, labels, position);
        fillResolutions();
        dialog = new AlertDialog.Builder(owner).setTitle(R.string.quality_title).setView(panel)
                .setNeutralButton(R.string.automatic, (d, which) -> listener.apply(null))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.apply, (d, which) -> listener.apply(selected)).create();
    }

    private void fill(Spinner spinner, List<String> labels, int position) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(owner, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(position, false);
        spinner.setEnabled(labels.size() > 1);
        spinner.setOnItemSelectedListener(this);
    }

    private void fillResolutions() {
        resolutions.clear();
        List<String> labels = new ArrayList<>();
        int position = 0;
        long distance = Long.MAX_VALUE;
        for (Size mode : modes) {
            if (mode.type != selected.type) continue;
            String label = PreviewModes.resolution(mode);
            if (labels.contains(label)) continue;
            long diff = Math.abs(PreviewModes.area(selected) - PreviewModes.area(mode));
            if (diff < distance || PreviewModes.sameResolution(mode, selected)) {
                position = labels.size();
                distance = diff;
            }
            resolutions.add(mode);
            labels.add(label);
        }
        fill(resolution, labels, position);
        fillRates(resolutions.get(position));
    }

    private void fillRates(Size size) {
        rates.clear();
        List<String> labels = new ArrayList<>();
        int position = 0;
        for (Size mode : modes) {
            if (mode.type != size.type || !PreviewModes.sameResolution(mode, size)) continue;
            if (rates.isEmpty() || Math.abs(mode.fps - selected.fps) < Math.abs(rates.get(position).fps - selected.fps)) {
                position = rates.size();
            }
            rates.add(mode);
            labels.add(owner.getString(R.string.fps_value, mode.fps));
        }
        selected = rates.get(position);
        fill(rate, labels, position);
    }

    @Override public void onItemSelected(AdapterView<?> view, View row, int pos, long id) {
        if (pos < 0 || pos != view.getSelectedItemPosition()) return;
        if (view == format && formats.get(pos).type != selected.type) {
            selected = new Size(formats.get(pos).type, selected.width, selected.height, selected.fps, null);
            fillResolutions();
        } else if (view == resolution && !PreviewModes.sameResolution(resolutions.get(pos), selected)) {
            fillRates(resolutions.get(pos));
        } else if (view == rate) {
            selected = rates.get(pos);
        }
    }

    @Override public void onNothingSelected(AdapterView<?> view) { }
}
