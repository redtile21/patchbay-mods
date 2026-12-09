package dev.local.arrangements;

import bitwig.obf.SS; // what a renamable label shows and how it renames
import bitwig.obf.cMe; // Project Panel > Sections view
import bitwig.obf.doR; // framed / padded container
import bitwig.obf.dqY; // Bitwig's UI thread
import bitwig.obf.dus; // a label the user can rename (double-click), as Bitwig's track names
import bitwig.obf.dvK; // label alignment
import bitwig.obf.dws; // a widget
import bitwig.obf.dwm; // text label
import bitwig.obf.dXW; // a row or column of widgets
import bitwig.obf.elm; // color value
import bml.inspector.BlockContext;
import bml.inspector.Rows;
import com.bitwig.base.geom.A1A; // border sides enum
import com.bitwig.flt.document.core.iface.esF; // project document model
import com.bitwig.flt.document.core.iface.LI; // track container
import com.bitwig.flt.document.core.master.nB3; // project document (Undo)
import com.bitwig.flt.document.core.master.tTS; // track tree
import com.bitwig.flt.widget.theme.znd; // theme

import java.util.EnumSet;
import java.util.function.Consumer;

/**
 * The Arrangements block at the top of Project Panel > Sections (above Launcher Scenes): a dropdown to switch,
 * Previous and Next, the active arrangement's name (double-click to rename), and buttons for New, Duplicate,
 * Delete and moving it in the list.
 *
 * Every change runs after Bitwig has finished handling the click or the dropdown (posted to the UI thread), so the
 * switch is an Undo step of its own, then the block reads the index again.
 */
public final class ArrangementBlock {
    private ArrangementBlock() {}

    /** Inserts the Arrangements block at the top of Project Panel > Sections, pushing Launcher Scenes down. */
    static void attachToProjectSections(cMe sections, esF document) {
        try {
            dws content = sections.jE_();
            if (!(content instanceof dXW column)) {
                Fields.MOD.log("Project Panel > Sections has unexpected content: " + Names.of(content));
                return;
            }
            dws block = createBlock(sections, document);
            doR padded = doR.sxw(block, 2, 2, 2, 4);
            column.a_(padded, 0);
        } catch (Throwable t) {
            Fields.MOD.log("attaching Arrangements block to Project Panel > Sections failed", t);
        }
    }

    /** Wraps the controls in Bitwig's Inspector block frame (header + dark section body). */
    private static dws createBlock(cMe host, esF document) {
        dwm title = dwm.gou("ARRANGEMENTS");
        title.PDZ(dvK.oUy);
        title.sxw(((znd) host.jl_()).zId().sxw("Bold Smaller"));
        title.oUy((elm) host.iEL().rTt());
        title.KvU(0.5f);
        doR headerFrame = doR.sxw(title, 0, 0, 3, 3);
        headerFrame.tUk(true);

        BlockContext context = new BlockContext(null, host);
        dws controls = (dws) build(context, host, document);

        dXW bodyColumn = dXW.cyM(3);
        bodyColumn.gs(controls);
        doR bodyFrame = doR.oUy(bodyColumn, 3);
        bodyFrame.tUk(true);
        bodyFrame.cyM(host.iEL().PVq());
        bodyFrame.sxw(host.qXe().sxw("Inspector Section").sxw(EnumSet.noneOf(A1A.class)));
        bodyFrame.yzu(true);

        dXW outer = dXW.cyM(2);
        outer.gs(headerFrame);
        outer.gs(bodyFrame);
        doR block = doR.oUy(outer, 0);
        block.cyM(host.iEL().cAX());
        block.sxw(host.qXe().KvU().FUU());
        block.yzu(false);
        return block;
    }

    private static Object build(BlockContext context, Object panel, esF document) {
        Rows.Choice[] choice = new Rows.Choice[1];
        Runnable refresh = () -> {
            try {
                choice[0].options(labels(panel, document));
                Rows.refresh(context);
            } catch (Throwable t) {
                Fields.MOD.log("refreshing the Arrangements block failed: " + t);
            }
        };
        choice[0] = Rows.choice(context, "Arrangement", labels(panel, document),
                () -> {
                    Index index = index(panel, document);
                    return index == null ? 0 : Math.max(0, index.position(index.active));
                },
                position -> later(panel, document, refresh, project -> Engine.switchTo(project, position)));

        dXW stepRow = dXW.FUU(3); // side by side
        stepRow.gs((dws) Rows.button(context, "◀ Previous", () -> later(panel, document, refresh, p -> Engine.next(p, -1)),
                () -> position(panel, document) > 0));
        stepRow.gs((dws) Rows.button(context, "Next ▶", () -> later(panel, document, refresh, p -> Engine.next(p, 1)),
                () -> position(panel, document) >= 0 && position(panel, document) < count(panel, document) - 1));

        Object name = nameRow(context, panel, document, refresh);

        dXW editRow = dXW.FUU(3); // side by side
        editRow.gs((dws) Rows.button(context, "New", () -> later(panel, document, refresh, Engine::create)));
        editRow.gs((dws) Rows.button(context, "Duplicate", () -> later(panel, document, refresh, Engine::duplicate)));
        editRow.gs((dws) Rows.button(context, "Delete", () -> later(panel, document, refresh, Engine::delete),
                () -> count(panel, document) > 1));

        dXW moveRow = dXW.FUU(3);
        moveRow.gs((dws) Rows.button(context, "◀ Move", () -> later(panel, document, refresh, p -> Engine.move(p, -1)),
                () -> position(panel, document) > 0));
        moveRow.gs((dws) Rows.button(context, "Move ▶", () -> later(panel, document, refresh, p -> Engine.move(p, 1)),
                () -> position(panel, document) < count(panel, document) - 1));

        Object restore = Rows.when(context, () -> offered(panel) != null,
                Rows.text(context, null, () -> {
                    Backup.Contents backup = offered(panel);
                    return backup == null ? "" : "This project lost its arrangements; the backup has "
                            + backup.index().arrangements.size() + ".";
                }),
                Rows.button(context, "Restore from Backup", () -> dqY.qXe().asyncExec(() -> {
                    try { Backup.restore(Owners.open(panel)); } catch (Throwable t) { Fields.MOD.log("Restore failed", t); }
                    refresh.run();
                })));
        Object column = Rows.column(restore, choice[0].row(), stepRow, name, editRow, moveRow);
        Fields.watchIndex(refresh); // follows Undo, Redo and changes from the actions
        fillWhenShown(panel, document, refresh, 0);
        return column;
    }

    /**
     * Refreshes the block once it is shown on the UI thread, retrying for a few frames if the project isn't ready yet.
     */
    private static void fillWhenShown(Object panel, esF document, Runnable refresh, int attempt) {
        dqY.qXe().asyncExec(() -> {
            if (projectOf(document, panel) != null) refresh.run();
            else if (attempt < 20) fillWhenShown(panel, document, refresh, attempt + 1);
            else Fields.MOD.log("the Arrangements block found no project to show");
        });
    }

    /** "Name" and the active arrangement's name, which a double-click renames, as Bitwig's track names. */
    private static Object nameRow(BlockContext context, Object panel, esF document, Runnable refresh) {
        Object shown = Rows.text(context, null, () -> {
            Index index = index(panel, document);
            return index == null ? "" : index.active().name();
        });
        SS naming = new SS() {
            @Override public String PDZ() {
                Index index = index(panel, document);
                return index == null ? "" : index.active().name();
            }
            @Override public void PDZ(String newName) {
                later(panel, document, refresh, project -> Engine.rename(project, newName));
            }
        };
        try {
            dus label = dus.sxw(naming, (dws) shown);
            label.PDZ(true); // rename on double-click
            return labelled(context, label);
        } catch (Throwable t) {
            Fields.MOD.log("the rename field couldn't be made; the name is shown read-only: " + t);
            return Rows.text(context, "Name", () -> {
                Index index = index(panel, document);
                return index == null ? "" : index.active().name();
            });
        }
    }

    /** The rename field with a "Name" label beside it, as Bitwig's Inspector rows. */
    private static Object labelled(BlockContext context, dus label) {
        dXW row = dXW.FUU(3);
        row.gs((dws) Rows.text(context, null, () -> "Name"));
        row.gs(label);
        return row;
    }

    // ---------- The project the block is in ----------

    private static nB3 projectOf(esF document, Object panel) {
        if (document != null) {
            try {
                LI root = document.stE().nRx();
                if (root instanceof tTS tracks) {
                    nB3 project = tracks.cc_();
                    if (project != null) return project;
                }
            } catch (Throwable ignored) {
                // fall back to widget-based lookup
            }
        }
        return Owners.project(panel, false);
    }

    private static Index index(Object panel, esF document) {
        nB3 project = projectOf(document, panel);
        if (project == null) return null;
        try { return Engine.index(project); } catch (Throwable t) { return null; }
    }

    private static Backup.Contents offered(Object panel) {
        try { return Backup.offered(Owners.open(panel)); } catch (Throwable t) { return null; }
    }

    private static String[] labels(Object panel, esF document) {
        Index index = index(panel, document);
        if (index == null) return new String[] { "—" };
        String[] labels = new String[index.arrangements.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = (i + 1) + "  " + index.arrangements.get(i).name();
        return labels;
    }

    private static int count(Object panel, esF document) {
        Index index = index(panel, document);
        return index == null ? 0 : index.arrangements.size();
    }

    private static int position(Object panel, esF document) {
        Index index = index(panel, document);
        return index == null ? -1 : index.position(index.active);
    }

    /** Runs an operation after Bitwig has finished handling the current click or change, then refreshes the block. */
    private static void later(Object panel, esF document, Runnable refresh, Consumer<nB3> operation) {
        dqY.qXe().asyncExec(() -> {
            nB3 project = projectOf(document, panel);
            if (project == null) project = Owners.project(panel);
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
