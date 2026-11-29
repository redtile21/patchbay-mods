package dev.local.arrangements;

import bitwig.obf.Abp; // what a renamable label shows and how it renames
import bitwig.obf.duF; // a label the user can rename (double-click), as Bitwig's track names
import bitwig.obf.dwF; // a widget
import bitwig.obf.dXL; // a row or column of widgets
import bitwig.obf.drf; // Bitwig's UI thread
import bml.inspector.BlockContext;
import bml.inspector.Blocks;
import bml.inspector.Context;
import bml.inspector.InspectorProvider;
import bml.inspector.Rows;
import com.bitwig.flt.document.core.master.CmH;

import java.util.function.Consumer;

/**
 * The Arrangements block at the top of the Track Inspector: a dropdown to switch, Previous and Next, the active
 * arrangement's name (double-click to rename), and buttons for New, Duplicate, Delete and moving it in the list.
 *
 * Every change runs after Bitwig has finished handling the click or the dropdown (posted to the UI thread), so the
 * switch is an Undo step of its own, then the block reads the index again.
 */
public final class ArrangementBlock implements InspectorProvider {
    @Override
    public void declare(Blocks blocks) {
        blocks.block("arrangements", "Arrangements")
              .in(Context.TRACK)
              .top()
              .content(ArrangementBlock::build);
    }

    private static Object build(BlockContext context) {
        Object panel = context.panel();
        Rows.Choice[] choice = new Rows.Choice[1];
        Runnable refresh = () -> {
            try {
                choice[0].options(labels(panel));
                Rows.refresh(context);
            } catch (Throwable t) {
                Fields.MOD.log("refreshing the Arrangements block failed: " + t);
            }
        };
        choice[0] = Rows.choice(context, "Arrangement", labels(panel),
                () -> {
                    Index index = index(panel);
                    return index == null ? 0 : Math.max(0, index.position(index.active));
                },
                position -> later(panel, refresh, project -> Engine.switchTo(project, position)));

        dXL stepRow = dXL.BBg(3); // side by side
        stepRow.IvP((dwF) Rows.button(context, "◀ Previous", () -> later(panel, refresh, p -> Engine.next(p, -1)),
                () -> position(panel) > 0));
        stepRow.IvP((dwF) Rows.button(context, "Next ▶", () -> later(panel, refresh, p -> Engine.next(p, 1)),
                () -> position(panel) >= 0 && position(panel) < count(panel) - 1));

        Object name = nameRow(context, panel, refresh);

        dXL editRow = dXL.BBg(3); // side by side
        editRow.IvP((dwF) Rows.button(context, "New", () -> later(panel, refresh, Engine::create)));
        editRow.IvP((dwF) Rows.button(context, "Duplicate", () -> later(panel, refresh, Engine::duplicate)));
        editRow.IvP((dwF) Rows.button(context, "Delete", () -> later(panel, refresh, Engine::delete),
                () -> count(panel) > 1));

        dXL moveRow = dXL.BBg(3);
        moveRow.IvP((dwF) Rows.button(context, "◀ Move", () -> later(panel, refresh, p -> Engine.move(p, -1)),
                () -> position(panel) > 0));
        moveRow.IvP((dwF) Rows.button(context, "Move ▶", () -> later(panel, refresh, p -> Engine.move(p, 1)),
                () -> position(panel) < count(panel) - 1));

        Object restore = Rows.when(context, () -> offered(panel) != null,
                Rows.text(context, null, () -> {
                    Backup.Contents backup = offered(panel);
                    return backup == null ? "" : "This project lost its arrangements; the backup has "
                            + backup.index().arrangements.size() + ".";
                }),
                Rows.button(context, "Restore from Backup", () -> drf.EO().asyncExec(() -> {
                    try { Backup.restore(Owners.open(panel)); } catch (Throwable t) { Fields.MOD.log("Restore failed", t); }
                    refresh.run();
                })));
        Object column = Rows.column(restore, choice[0].row(), stepRow, name, editRow, moveRow);
        Fields.watchIndex(refresh); // follows Undo, Redo and changes from the actions
        fillWhenShown(panel, refresh, 0);
        return column;
    }

    /**
     * The Inspector builds the block before it's in a window, when the project can't be found yet, so the list is
     * filled once the block is shown: after the build, retried for a few frames until the project is found.
     */
    private static void fillWhenShown(Object panel, Runnable refresh, int attempt) {
        drf.EO().asyncExec(() -> {
            if (Owners.project(panel, false) != null) refresh.run();
            else if (attempt < 20) fillWhenShown(panel, refresh, attempt + 1);
            else Fields.MOD.log("the Arrangements block found no project to show");
        });
    }

    /** "Name" and the active arrangement's name, which a double-click renames, as Bitwig's track names. */
    private static Object nameRow(BlockContext context, Object panel, Runnable refresh) {
        Object shown = Rows.text(context, null, () -> {
            Index index = index(panel);
            return index == null ? "" : index.active().name();
        });
        Abp naming = new Abp() {
            @Override public String Gef() {
                Index index = index(panel);
                return index == null ? "" : index.active().name();
            }
            @Override public void Gef(String newName) {
                later(panel, refresh, project -> Engine.rename(project, newName));
            }
        };
        try {
            duF label = duF.beI(naming, (dwF) shown);
            label.Gef(true); // rename on double-click
            return labelled(context, label);
        } catch (Throwable t) {
            Fields.MOD.log("the rename field couldn't be made; the name is shown read-only: " + t);
            return Rows.text(context, "Name", () -> {
                Index index = index(panel);
                return index == null ? "" : index.active().name();
            });
        }
    }

    /** The rename field with a "Name" label beside it, as Bitwig's Inspector rows. */
    private static Object labelled(BlockContext context, duF label) {
        dXL row = dXL.BBg(3);
        row.IvP((dwF) Rows.text(context, null, () -> "Name"));
        row.IvP(label);
        return row;
    }

    // ---------- The project the block is in ----------

    private static Index index(Object panel) {
        CmH project = Owners.project(panel, false);
        if (project == null) return null;
        try { return Engine.index(project); } catch (Throwable t) { return null; }
    }

    private static Backup.Contents offered(Object panel) {
        try { return Backup.offered(Owners.open(panel)); } catch (Throwable t) { return null; }
    }

    private static String[] labels(Object panel) {
        Index index = index(panel);
        if (index == null) return new String[] { "—" };
        String[] labels = new String[index.arrangements.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = (i + 1) + "  " + index.arrangements.get(i).name();
        return labels;
    }

    private static int count(Object panel) {
        Index index = index(panel);
        return index == null ? 0 : index.arrangements.size();
    }

    private static int position(Object panel) {
        Index index = index(panel);
        return index == null ? -1 : index.position(index.active);
    }

    /** Runs an operation after Bitwig has finished handling the current click or change, then refreshes the block. */
    private static void later(Object panel, Runnable refresh, Consumer<CmH> operation) {
        drf.EO().asyncExec(() -> {
            CmH project = Owners.project(panel);
            if (project == null) {
                Engine.toast("no open project");
                return;
            }
            try {
                operation.accept(project);
            } catch (Throwable t) {
                Fields.MOD.log("Arrangements block action failed", t);
                Engine.toast("that didn't work (see the log)");
            }
            refresh.run();
        });
    }
}
