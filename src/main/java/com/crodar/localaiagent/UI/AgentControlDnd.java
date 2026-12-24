/*
 * Copyright 2026 Danil.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.crodar.localaiagent.UI;

import java.awt.Component;
import java.awt.Container;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.netbeans.api.project.Project;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.nodes.Node;
import org.openide.nodes.NodeTransfer;
import org.openide.util.Exceptions;
import org.openide.util.Lookup;

/**
 * Installs drop targets and converts dropped NetBeans or OS objects into
 * project and resource callbacks.
 */
public final class AgentControlDnd {

    /**
     * Receives successfully extracted drop objects. Returning {@code false}
     * tells the drop target that no object was registered.
     */
    public interface DropHandler {
        boolean addProject(Project project);

        boolean addResource(FileObject file);
    }

    private final DropHandler handler;
    private final DropTargetAdapter adapter = new DropTargetAdapter() {
        @Override
        public void dragEnter(DropTargetDragEvent event) {
            updateDrag(event);
        }

        @Override
        public void dragOver(DropTargetDragEvent event) {
            updateDrag(event);
        }

        @Override
        public void drop(DropTargetDropEvent event) {
            handleDrop(event);
        }
    };

    public AgentControlDnd(DropHandler handler) {
        this.handler = Objects.requireNonNull(handler, "handler");
    }

    /**
     * Installs the same adapter on a component and all of its descendants.
     * DropTarget is not inherited by child components.
     *
     * @param component root component to install on
     */
    public void install(Component component) {
        installDropTargets(component, adapter);
    }

    private void updateDrag(DropTargetDragEvent event) {
        if (canAccept(event.getTransferable())) {
            event.acceptDrag(preferredAction(event.getSourceActions()));
        } else {
            event.rejectDrag();
        }
    }

    private boolean canAccept(Transferable transferable) {
        if (transferable == null) {
            return false;
        }
        try {
            // Do not read transfer data while dragEnter/dragOver is delivered.
            // Some IDE sources make that data available only at drop time.
            return transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                    || hasIdeFlavor(transferable);
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean hasIdeFlavor(Transferable transferable) {
        if (transferable == null) {
            return false;
        }
        try {
            DataFlavor[] flavors = transferable.getTransferDataFlavors();
            if (flavors != null) {
                for (DataFlavor flavor : flavors) {
                    if (isIdeFlavor(flavor)) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
            // The drop handler will reject an unsupported transferable.
        }
        return false;
    }

    private boolean isIdeFlavor(DataFlavor flavor) {
        if (flavor == null) {
            return false;
        }
        Class<?> type = flavor.getRepresentationClass();
        if (type != null) {
            if (Project.class.isAssignableFrom(type)
                    || FileObject.class.isAssignableFrom(type)
                    || DataObject.class.isAssignableFrom(type)
                    || Lookup.class.isAssignableFrom(type)
                    || Node.class.isAssignableFrom(type)) {
                return true;
            }
            if (type.isArray() && Node.class.isAssignableFrom(type.getComponentType())) {
                return true;
            }
        }
        String mimeType = flavor.getMimeType();
        if (mimeType == null) {
            return false;
        }
        String normalized = mimeType.toLowerCase(Locale.ROOT);
        return normalized.contains("openide")
                && (normalized.contains("node")
                || normalized.contains("project")
                || normalized.contains("dataobject"));
    }

    /**
     * NodeTransfer is checked first because a project drag can also expose a
     * file-list flavor for its root directory.
     */
    private Object extractDragObject(Transferable transferable) {
        if (transferable == null) {
            return null;
        }
        try {
            Object fromNodes = extractFromNodes(NodeTransfer.nodes(
                    transferable, NodeTransfer.DND_COPY_OR_MOVE));
            if (fromNodes != null) {
                return fromNodes;
            }
        } catch (Exception ignored) {
            // Try the individual flavors below.
        }

        DataFlavor[] flavors;
        try {
            flavors = transferable.getTransferDataFlavors();
        } catch (Exception ignored) {
            return null;
        }
        Object firstFile = null;
        if (flavors != null) {
            for (DataFlavor flavor : flavors) {
                try {
                    Object fromData = extractFromData(transferable.getTransferData(flavor));
                    if (fromData instanceof Project project) {
                        return project;
                    }
                    if (firstFile == null && fromData instanceof FileObject file) {
                        firstFile = file;
                    }
                } catch (Exception ignored) {
                    // Some flavors are not readable; try the remaining ones.
                }
            }
        }
        return firstFile;
    }

    private Object extractFromData(Object data) {
        if (data instanceof Project project) {
            return project;
        }
        if (data instanceof Node[] nodes) {
            return extractFromNodes(nodes);
        }
        if (data instanceof Node node) {
            return extractFromNodes(new Node[]{node});
        }
        if (data instanceof DataObject dataObject) {
            return dragObjectFromFile(dataObject.getPrimaryFile());
        }
        if (data instanceof FileObject file) {
            return dragObjectFromFile(file);
        }
        if (data instanceof File file) {
            return dragObjectFromFile(FileUtil.toFileObject(file));
        }
        if (data instanceof Lookup lookup) {
            FileObject file = fileFromLookup(lookup);
            Project project = lookup.lookup(Project.class);
            if (project != null) {
                FileObject root = project.getProjectDirectory();
                if (file == null || root == null || samePath(file, root)) {
                    return project;
                }
            }
            return dragObjectFromFile(file);
        }
        return null;
    }

    private Object extractFromNodes(Node[] nodes) {
        if (nodes == null) {
            return null;
        }

        // A project node can also contain a DataObject for its root. Do not
        // mistake a regular file node for a project when both are present.
        for (Node node : nodes) {
            if (node == null) {
                continue;
            }
            Lookup lookup = node.getLookup();
            if (lookup == null) {
                continue;
            }

            Project project = lookup.lookup(Project.class);
            if (project == null) {
                // Some project nodes expose only AbstractNode in their lookup.
                project = lookup.lookupAll(Object.class)
                        .stream()
                        .filter(Project.class::isInstance)
                        .map(Project.class::cast)
                        .findFirst()
                        .orElse(null);
            }
            if (project == null) {
                continue;
            }
            FileObject file = fileFromLookup(lookup);
            FileObject root = project.getProjectDirectory();
            if (file == null || root == null || samePath(file, root)) {
                return project;
            }
        }

        // Prefer a project root over an ordinary file when a drag contains
        // several nodes and only some of them expose Project directly.
        for (Node node : nodes) {
            if (node == null) {
                continue;
            }
            Project project = projectForRoot(fileFromLookup(node.getLookup()));
            if (project != null) {
                return project;
            }
        }

        for (Node node : nodes) {
            if (node == null) {
                continue;
            }
            FileObject file = fileFromLookup(node.getLookup());
            if (file != null) {
                return file;
            }
        }
        return null;
    }

    private Object dragObjectFromFile(FileObject file) {
        if (file == null) {
            return null;
        }
        Project project = projectForRoot(file);
        return project == null ? file : project;
    }

    private Project projectForRoot(FileObject file) {
        if (file == null || !file.isFolder()) {
            return null;
        }
        try {
            // FileOwnerQuery also covers project types whose nodes do not
            // expose Project directly, such as HTML/web projects.
            Project project = org.netbeans.api.project.FileOwnerQuery.getOwner(file);
            if (project != null && samePath(project.getProjectDirectory(), file)) {
                return project;
            }
        } catch (RuntimeException ignored) {
            // The file can still be granted as a regular resource.
        }
        return null;
    }

    private FileObject fileFromLookup(Lookup lookup) {
        if (lookup == null) {
            return null;
        }
        DataObject dataObject = lookup.lookup(DataObject.class);
        if (dataObject != null) {
            FileObject file = dataObject.getPrimaryFile();
            if (file != null) {
                return file;
            }
        }
        return lookup.lookup(FileObject.class);
    }

    private boolean samePath(FileObject first, FileObject second) {
        return first != null && second != null
                && (first.equals(second)
                || Objects.equals(first.getPath(), second.getPath()));
    }

    private void handleDrop(DropTargetDropEvent event) {
        try {
            Transferable transferable = event.getTransferable();
            if (transferable == null) {
                event.rejectDrop();
                return;
            }

            Object dropped = extractDragObject(transferable);
            // IDE objects must be handled before the OS file-list flavor:
            // a dragged project can expose both.
            if (dropped instanceof Project project) {
                acceptDrop(event);
                event.dropComplete(handler.addProject(project));
                return;
            }
            if (dropped instanceof FileObject file) {
                acceptDrop(event);
                event.dropComplete(handler.addResource(file));
                return;
            }

            if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                acceptDrop(event);
                boolean completed = false;
                Object data = transferable.getTransferData(DataFlavor.javaFileListFlavor);
                if (data instanceof List<?> files) {
                    for (Object item : files) {
                        if (!(item instanceof File file)) {
                            continue;
                        }
                        Object droppedItem = dragObjectFromFile(FileUtil.toFileObject(file));
                        if (droppedItem instanceof Project project) {
                            completed |= handler.addProject(project);
                        } else if (droppedItem instanceof FileObject resource) {
                            completed |= handler.addResource(resource);
                        }
                    }
                }
                event.dropComplete(completed);
                return;
            }

            event.rejectDrop();
        } catch (Exception ex) {
            event.rejectDrop();
            Exceptions.printStackTrace(ex);
        }
    }

    private int preferredAction(int sourceActions) {
        if ((sourceActions & DnDConstants.ACTION_COPY) != 0) {
            return DnDConstants.ACTION_COPY;
        }
        if ((sourceActions & DnDConstants.ACTION_MOVE) != 0) {
            return DnDConstants.ACTION_MOVE;
        }
        return DnDConstants.ACTION_COPY;
    }

    private void acceptDrop(DropTargetDropEvent event) {
        int action = event.getDropAction();
        if (action != DnDConstants.ACTION_COPY && action != DnDConstants.ACTION_MOVE) {
            action = preferredAction(event.getSourceActions());
        }
        event.acceptDrop(action);
    }

    private void installDropTargets(Component component, DropTargetAdapter dropTargetAdapter) {
        if (component == null) {
            return;
        }
        component.setDropTarget(new DropTarget(
                component, DnDConstants.ACTION_COPY_OR_MOVE, dropTargetAdapter, true));
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                installDropTargets(child, dropTargetAdapter);
            }
        }
    }
}
