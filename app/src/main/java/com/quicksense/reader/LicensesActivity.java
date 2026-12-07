package com.quicksense.reader;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Notice and full license text for the open source parts of QuickSense. */
public class LicensesActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        LinearLayout body = Ui.page(this, "Open source licenses", "The parts of QuickSense that come from other projects.");
        TextView h = Ui.text(this, "jump3r, MP3 encoder", 22, true);
        h.setAccessibilityHeading(true);
        body.addView(h);
        body.addView(Ui.text(this, "MP3 recording uses jump3r 1.0.5, a Java port of the LAME MP3 encoder. It is used unmodified under the GNU Lesser General Public License, version 2.1 or later. "
                + "Project and source code: https://github.com/Sciss/jump3r . The matching source and the build and relinking instructions are in the QuickSense source code, in third_party/jump3r and BUILDING.md. "
                + "You may replace the library with your own modified version and rebuild the app. This library comes with no warranty. The full license follows.", 18, true));
        TextView lh = Ui.text(this, "GNU LGPL 2.1, full text", 22, true);
        lh.setAccessibilityHeading(true);
        body.addView(lh);
        String t;
        try {
            InputStream in = getAssets().open("lgpl-2.1.txt");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            in.close();
            t = o.toString("UTF-8");
        } catch (Exception e) {
            t = "The license text could not be loaded. It is at https://www.gnu.org/licenses/lgpl-2.1.txt";
        }
        TextView lt = Ui.text(this, t, 16, true);
        lt.setTextIsSelectable(true);
        body.addView(lt);
    }
}
