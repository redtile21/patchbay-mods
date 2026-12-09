package dev.local.arrangements;

import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import bml.actions.Submenu;
import com.bitwig.flt.document.core.master.nB3;

import java.util.function.Consumer;

/**
 * The mod's actions, split by how often they're used. The Track Inspector's Arrangements block has the everyday
 * editing (switch, Previous and Next, rename, New, Duplicate, Delete, move), so the menus don't repeat it.
 *
 * - Commander and shortcuts (category "Arrangements"), in no menu: Next and Previous Arrangement, Switch to
 *   Arrangement 1 to 9, New Arrangement, Duplicate Arrangement.
 * - The Play menu (beside the transport's Play button): one Arrangements submenu with the utilities, menu-only:
 *   Show All, Export as Projects, Check Arrangements, Restore from Backup, Show Trash, Restore Deleted Arrangement,
 *   Restore Deleted Track. The framework orders the submenu alphabetically by menu label.
 *
 * Action IDs are stored in users' shortcut settings: never change one.
 */
public final class ArrangementActions implements ActionProvider {
    private static final String CATEGORY = "arrangements";

    @Override
    public void declare(Actions actions) {
        actions.category(CATEGORY, "Arrangements");

        add(actions.action("arrangements_next", "Next Arrangement"), "Next Arrangement", project -> Engine.next(project, 1));
        add(actions.action("arrangements_previous", "Previous Arrangement"), "Previous Arrangement",
                project -> Engine.next(project, -1));
        for (int n = 1; n <= 9; n++) {
            int position = n - 1;
            add(actions.action("arrangements_switch_" + n, "Switch to Arrangement " + n), "Switch to Arrangement " + n,
                    project -> {
                        if (position >= Engine.index(project).arrangements.size()) Engine.toast("there's no arrangement " + (position + 1));
                        else Engine.switchTo(project, position);
                    });
        }
        add(actions.action("arrangements_new", "New Arrangement"), "New Arrangement", Engine::create);
        add(actions.action("arrangements_duplicate", "Duplicate Arrangement"), "Duplicate Arrangement", Engine::duplicate);

        Submenu menu = actions.submenu("arrangements_menu", "Arrangements").in(Menu.PLAY);
        add(menu.action("arrangements_show", "Show Arrangements").menuLabel("Show All").menuOnly(), "Show Arrangements",
                Engine::show);
        menu.action("arrangements_export", "Export Arrangements as Projects")
            .menuLabel("Export as Projects")
            .menuOnly()
            .onRun(context -> guarded("Export Arrangements as Projects", () -> Export.run(Owners.open(context.widget()))));
        add(menu.action("arrangements_check", "Check Arrangements").menuOnly(), "Check Arrangements", Engine::check);
        add(menu.action("arrangements_trash", "Show Arrangements Trash").menuLabel("Show Trash").menuOnly(),
                "Show Arrangements Trash", Trash::show);
        add(menu.action("arrangements_restore_deleted", "Restore Deleted Arrangement").menuOnly(),
                "Restore Deleted Arrangement", Trash::restoreArrangement);
        menu.action("arrangements_restore_track", "Restore Deleted Track")
            .menuOnly()
            .onRun(context -> {
                nB3 project = Owners.project(context.widget());
                if (project == null) { Engine.toast("no open project"); return; }
                guarded("Restore Deleted Track",
                        () -> Trash.restoreTrack(project, TrackSelection.forAction(context.selection(), context.widget())));
            });
        menu.action("arrangements_restore", "Restore Arrangements from Backup")
            .menuLabel("Restore from Backup")
            .menuOnly()
            .onRun(context -> guarded("Restore Arrangements from Backup", () -> Backup.restore(Owners.open(context.widget()))));
    }

    /** Runs the operation on the action's project, logging and reporting a failure. */
    private static void add(bml.actions.Action action, String label, Consumer<nB3> run) {
        action.category(CATEGORY)
              .onRun(context -> {
                  nB3 project = Owners.project(context.widget());
                  if (project == null) {
                      Engine.toast("no open project");
                      return;
                  }
                  guarded(label, () -> run.accept(project));
              });
    }

    private static void guarded(String label, Runnable run) {
        try {
            run.run();
        } catch (Throwable t) {
            Fields.MOD.log(label + " failed", t);
            Engine.toast(label + " failed (see the log)");
        }
    }
}
