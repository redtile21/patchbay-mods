package dev.local.arrangements;

import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import com.bitwig.flt.document.core.master.CmH;

import java.util.function.Consumer;

/**
 * The mod's actions: shortcuts and Commander entries (Settings > Shortcuts, category "Arrangements"), also in the
 * menu beside the transport's Play button. The Arrangements panel (M2) will hold the same commands.
 */
public final class ArrangementActions implements ActionProvider {
    @Override
    public void declare(Actions actions) {
        actions.category("arrangements", "Arrangements");
        add(actions, "arrangements_next", "Next Arrangement", project -> Engine.next(project, 1));
        add(actions, "arrangements_previous", "Previous Arrangement", project -> Engine.next(project, -1));
        add(actions, "arrangements_new", "New Arrangement", Engine::create);
        add(actions, "arrangements_duplicate", "Duplicate Arrangement", Engine::duplicate);
        add(actions, "arrangements_delete", "Delete Arrangement", Engine::delete);
        add(actions, "arrangements_show", "Show Arrangements", Engine::show);
        add(actions, "arrangements_check", "Check Arrangements", Engine::check);
        add(actions, "arrangements_trash", "Show Arrangements Trash", Trash::show);
        add(actions, "arrangements_restore_deleted", "Restore Deleted Arrangement", Trash::restoreArrangement);
        actions.action("arrangements_restore_track", "Restore Deleted Track")
               .category("arrangements")
               .in(Menu.PLAY)
               .onRun(context -> {
                   CmH project = Owners.project(context.widget());
                   if (project == null) { Engine.toast("no open project"); return; }
                   try {
                       Trash.restoreTrack(project, TrackSelection.forAction(context.selection(), context.widget()));
                   } catch (Throwable t) {
                       Fields.MOD.log("Restore Deleted Track failed", t);
                       Engine.toast("Restore failed (see the log)");
                   }
               });
        actions.action("arrangements_restore", "Restore Arrangements from Backup")
               .category("arrangements")
               .in(Menu.PLAY)
               .onRun(context -> {
                   try {
                       Backup.restore(Owners.open(context.widget()));
                   } catch (Throwable t) {
                       Fields.MOD.log("Restore failed", t);
                       Engine.toast("Restore failed (see the log)");
                   }
               });
    }

    private static void add(Actions actions, String id, String label, Consumer<CmH> run) {
        actions.action(id, label)
               .category("arrangements")
               .in(Menu.PLAY)
               .onRun(context -> {
                   CmH project = Owners.project(context.widget());
                   if (project == null) {
                       Engine.toast("no open project");
                       return;
                   }
                   try {
                       run.accept(project);
                   } catch (Throwable t) {
                       Fields.MOD.log(label + " failed", t);
                       Engine.toast(label + " failed (see the log)");
                   }
               });
    }
}
