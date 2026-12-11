package com.winlator.xserver;

import android.util.SparseArray;

import com.winlator.xserver.events.SelectionClear;

import java.util.ArrayList;

public class SelectionManager implements XResourceManager.OnResourceLifecycleListener {
    public enum Change {OWNER_SET, WINDOW_DESTROYED, CLIENT_CLOSED}
    private final SparseArray<Selection> selections = new SparseArray<>();
    private final ArrayList<OnSelectionChangeListener> onSelectionChangeListeners = new ArrayList<>();

    public interface OnSelectionChangeListener {
        void onSelectionChange(int atom, Window owner, int timestamp, Change change);
    }

    public SelectionManager(WindowManager windowManager) {
        windowManager.addOnResourceLifecycleListener(this);
    }

    public static class Selection {
        public Window owner;
        private XClient client;
        private int timestamp;
    }

    public void setSelection(int atom, Window owner, XClient client, int timestamp) {
        Selection selection = getSelection(atom);
        if (selection.owner != null && selection.client != null && (owner == null || selection.client != client)) {
            selection.client.sendEvent(new SelectionClear(timestamp, selection.owner, atom));
        }
        selection.owner = owner;
        selection.client = client;
        selection.timestamp = timestamp;
        triggerOnSelectionChangeListeners(atom, owner, timestamp, Change.OWNER_SET);
    }

    public void addOnSelectionChangeListener(OnSelectionChangeListener onSelectionChangeListener) {
        onSelectionChangeListeners.add(onSelectionChangeListener);
    }

    private void triggerOnSelectionChangeListeners(int atom, Window owner, int timestamp, Change change) {
        for (OnSelectionChangeListener listener : onSelectionChangeListeners) listener.onSelectionChange(atom, owner, timestamp, change);
    }

    public Selection getSelection(int atom) {
        Selection selection = selections.get(atom);
        if (selection != null) return selection;
        selection = new Selection();
        selections.put(atom, selection);
        return selection;
    }

    @Override
    public void onFreeResource(XResource resource) {
        for (int i = 0; i < selections.size(); i++) {
            Selection selection = selections.valueAt(i);
            if (selection.owner == resource) {
                selection.owner = null;
                triggerOnSelectionChangeListeners(selections.keyAt(i), null, selection.timestamp, Change.WINDOW_DESTROYED);
            }
        }
    }
}
