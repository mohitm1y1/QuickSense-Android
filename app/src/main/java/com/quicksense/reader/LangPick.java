package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;

/**
 * One place to change the two translation languages, used by the Text Translator and by the picture
 * describer. Both screens and the Settings page read and write the same stored pair, so a change in
 * one is a change everywhere.
 */
final class LangPick {
    private LangPick() {}

    /** The secondary target language, the one Swap brings in. */
    static void pickSecondary(final Activity a, final Runnable after) {
        String[] names = LangStore.names(false);
        int checked = LangStore.indexOf(LangStore.other(a), false);
        new AlertDialog.Builder(a)
                .setTitle("Secondary language")
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        LangStore.setOther(a, LangStore.codeAt(which, false));
                        d.dismiss();
                        if (after != null) after.run();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** The list for one of the two languages. Auto-detect is offered for From only. */
    static void pick(final Activity a, final boolean isFrom, final Runnable after) {
        final boolean withAuto = isFrom;
        String[] names = LangStore.names(withAuto);
        int checked = LangStore.indexOf(isFrom ? LangStore.source(a) : LangStore.target(a), withAuto);
        new AlertDialog.Builder(a)
                .setTitle(isFrom ? "From language" : "To language")
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String code = LangStore.codeAt(which, withAuto);
                        if (isFrom) LangStore.setSource(a, code); else LangStore.setTarget(a, code);
                        d.dismiss();
                        if (after != null) after.run();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
