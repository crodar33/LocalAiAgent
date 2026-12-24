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
package com.crodar.localaiagent.service.resources;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import com.crodar.localaiagent.service.projects.ProjectRegistry;
import org.netbeans.api.project.ProjectInformation;

/**
 * Unit tests for {@link ResourceRegistry}: virtual-root grouping by common
 * ancestor, segment-based virtual path matching, safe-name display paths and
 * the revocation API.
 *
 * <p>
 * File objects and projects are mocked; {@link FileUtil} and
 * {@link ProjectUtils} are static-mocked so that hashing and project display
 * names stay deterministic.</p>
 *
 * @author Danil
 */
class ResourceRegistryTest {

    private static final String PROJECT_PATH = "/home/u/myproject";
    private static final String OTHER_PATH = "/home/u/other";

    private MockedStatic<FileUtil> fileUtilMock;
    private MockedStatic<ProjectUtils> projectUtilsMock;
    private ResourceRegistry registry;
    private ProjectRegistry projectRegistry;

    @BeforeEach
    void setUp() {
        // FileUtil.toFile is used only to hash physical paths. Mocked file
        // objects have no physical file, so the registry falls back to the
        // logical path, which keeps hashes deterministic in tests.
        fileUtilMock = mockStatic(FileUtil.class);
        projectUtilsMock = mockStatic(ProjectUtils.class);
        registry = new ResourceRegistry();
        projectRegistry = new ProjectRegistry();
    }

    @AfterEach
    void tearDown() {
        fileUtilMock.close();
        projectUtilsMock.close();
    }

    private static FileObject fileObject(String path, boolean folder) {
        FileObject fo = mock(FileObject.class);
        when(fo.getPath()).thenReturn(path);
        when(fo.getNameExt()).thenReturn(path.substring(path.lastIndexOf('/') + 1));
        when(fo.isFolder()).thenReturn(folder);
        when(fo.isValid()).thenReturn(true);
        return fo;
    }

    private static FileObject fileWithParent(String path, FileObject parent) {
        FileObject fo = fileObject(path, false);
        when(fo.getParent()).thenReturn(parent);
        return fo;
    }

    private Project mockProject(FileObject root, String displayName) {
        Project project = mock(Project.class);
        when(project.getProjectDirectory()).thenReturn(root);
        ProjectInformation info = mock(ProjectInformation.class);
        when(info.getDisplayName()).thenReturn(displayName);
        when(ProjectUtils.getInformation(project)).thenReturn(info);
        return project;
    }

    @Test
    void fileGrantsResolveOnlyToTheExactGrantedFile() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject data = fileObject(PROJECT_PATH + "/data", true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        FileObject file4 = fileWithParent(PROJECT_PATH + "/data/file4.txt", data);

        registry.grant(file1);
        registry.grant(file4);

        String root1 = "/" + ResourceRegistry.virtualRootKey(projectRoot);
        String root4 = "/" + ResourceRegistry.virtualRootKey(data);
        assertEquals(2, registry.grantedVirtualPaths().size());
        assertFalse(registry.isEmpty());

        // The granted files resolve at their exact virtual paths.
        assertEquals(file1, registry.resolve(root1 + "/file1.txt").orElseThrow());
        assertEquals(file4, registry.resolve(root4 + "/file4.txt").orElseThrow());

        // The containing folders stay closed: no browsing of the folder
        // itself and no access to its other contents.
        assertTrue(registry.resolve(root1).isEmpty());
        assertTrue(registry.resolve(root4).isEmpty());
        assertTrue(registry.resolve(root1 + "/sibling.txt").isEmpty());
        assertTrue(registry.resolve(root4 + "/other.txt").isEmpty());
        assertFalse(registry.isVirtualPath(root1));
        assertFalse(registry.isVirtualPath(root4));
        assertFalse(registry.isVirtualPath(root1 + "/sibling.txt"));
        assertTrue(registry.isVirtualPath(root1 + "/file1.txt"));
    }

    @Test
    void differentAncestorsGetDifferentVirtualRoots() {
        FileObject rootA = fileObject(PROJECT_PATH, true);
        FileObject rootB = fileObject(OTHER_PATH, true);

        registry.grant(fileWithParent(PROJECT_PATH + "/file1.txt", rootA));
        registry.grant(fileWithParent(OTHER_PATH + "/file2.txt", rootB));

        assertEquals(2, registry.grantedVirtualPaths().size());
    }

    @Test
    void grantedFolderResolvesToItselfAndToItsChildren() {
        FileObject data = fileObject(PROJECT_PATH + "/data", true);
        FileObject inner = fileObject(PROJECT_PATH + "/data/inner.txt", false);
        when(data.getFileObject("inner.txt")).thenReturn(inner);

        registry.grant(data);

        String root = registry.grantedVirtualPaths().get(0);
        assertEquals(data, registry.resolve(root).orElseThrow());
        assertEquals(inner, registry.resolve(root + "/inner.txt").orElseThrow());
    }

    @Test
    void partialSegmentMatchesAreRejected() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        registry.grant(fileWithParent(PROJECT_PATH + "/a.txt", projectRoot));

        String root = registry.grantedVirtualPaths().get(0);

        // "/tmp<hash>9" must not be treated as "/tmp<hash>" plus a child.
        assertFalse(registry.isVirtualPath(root + "9/b.txt"));
        assertTrue(registry.resolve(root + "9/b.txt").isEmpty());
        // The bare prefix without the hash is not a granted root either.
        assertFalse(registry.isVirtualPath("/" + ResourceRegistry.VIRTUAL_ROOT_PREFIX + "/b.txt"));
        assertTrue(registry.resolve("/" + ResourceRegistry.VIRTUAL_ROOT_PREFIX + "/b.txt").isEmpty());
    }

    @Test
    void parentTraversalInsideVirtualPathIsRejected() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        registry.grant(fileWithParent(PROJECT_PATH + "/a.txt", projectRoot));

        String root = registry.grantedVirtualPaths().get(0);
        assertTrue(registry.resolve(root + "/../secret.txt").isEmpty());
        assertTrue(registry.resolve(root + "/data/../../secret.txt").isEmpty());
    }

    @Test
    void normalizeUnifiesSeparatorsAndStripsLeadingSlashes() {
        assertEquals("tmp/abc", ResourceRegistry.normalize("/tmp/abc"));
        assertEquals("tmp/abc", ResourceRegistry.normalize("\\tmp\\abc"));
        assertEquals("tmp/abc", ResourceRegistry.normalize("///tmp/abc"));
        assertEquals("tmp", ResourceRegistry.normalize("/tmp"));
    }

    @Test
    void nullAndInvalidResourcesAreIgnored() {
        FileObject invalid = fileObject(PROJECT_PATH + "/gone.txt", false);
        when(invalid.isValid()).thenReturn(false);

        registry.grant(invalid);
        registry.grant(null);

        assertTrue(registry.isEmpty());
        assertTrue(registry.grantedVirtualPaths().isEmpty());
    }

    @Test
    void fileWithoutParentFolderIsIgnored() {
        // getParent() is not stubbed: the ancestor cannot be computed.
        registry.grant(fileObject("/orphan.txt", false));
        assertTrue(registry.isEmpty());
    }

    @Test
    void revokeAllDropsEveryGrant() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        registry.grant(fileWithParent(PROJECT_PATH + "/a.txt", projectRoot));
        assertFalse(registry.isEmpty());

        registry.revokeAll();

        assertTrue(registry.isEmpty());
        assertTrue(registry.grantedVirtualPaths().isEmpty());
        assertFalse(registry.isVirtualPath("/tmp00000000"));
        assertTrue(registry.isNoticePending());
    }

    @Test
    void virtualRootOfUsesAncestorFolderHash() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject data = fileObject(PROJECT_PATH + "/data", true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        FileObject file4 = fileWithParent(PROJECT_PATH + "/data/file4.txt", data);

        assertEquals("/" + ResourceRegistry.virtualRootKey(projectRoot), registry.virtualRootOf(file1));
        // The file inside data/ shares the virtual root of the data folder.
        assertEquals(registry.virtualRootOf(data), registry.virtualRootOf(file4));
        assertEquals("/" + ResourceRegistry.virtualRootKey(data), registry.virtualRootOf(data));
    }

    @Test
    void grantedVirtualPathsAreSortedAndSlashPrefixed() {
        FileObject rootA = fileObject(OTHER_PATH, true);
        FileObject rootB = fileObject(PROJECT_PATH, true);

        registry.grant(fileWithParent(OTHER_PATH + "/b.txt", rootA));
        registry.grant(fileWithParent(PROJECT_PATH + "/a.txt", rootB));

        List<String> paths = registry.grantedVirtualPaths();
        assertEquals(2, paths.size());
        for (String path : paths) {
            assertTrue(path.startsWith("/" + ResourceRegistry.VIRTUAL_ROOT_PREFIX));
            assertEquals(1 + ResourceRegistry.VIRTUAL_ROOT_PREFIX.length() + 8, path.length());
        }
        List<String> sorted = paths.stream().sorted().toList();
        assertEquals(sorted, paths);
    }

    @Test
    void shortHashIsDeterministicEightHexCharacters() {
        String hash = ResourceRegistry.shortHash(PROJECT_PATH);
        assertEquals(8, hash.length());
        assertTrue(hash.matches("[0-9a-f]{8}"));
        assertEquals(hash, ResourceRegistry.shortHash(PROJECT_PATH));
        assertFalse(hash.equals(ResourceRegistry.shortHash(OTHER_PATH)));
    }

    @Test
    void displayPathInsideRegisteredProjectUsesSafeName() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        projectRegistry.add(mockProject(projectRoot, "myproject"));
        registry.setProjectRegistry(projectRegistry);
        FileObject app = fileObject(PROJECT_PATH + "/src/main/App.java", false);

        String safeName = ProjectRegistry.safeNameOf("myproject", projectRoot);
        assertEquals(safeName + "/src/main/App.java", registry.displayPath(app));
    }

    @Test
    void displayPathForFolderEndsWithSlash() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        projectRegistry.add(mockProject(projectRoot, "myproject"));
        registry.setProjectRegistry(projectRegistry);
        FileObject src = fileObject(PROJECT_PATH + "/src", true);

        String safeName = ProjectRegistry.safeNameOf("myproject", projectRoot);
        assertEquals(safeName + "/src/", registry.displayPath(src));
    }

    @Test
    void resourceOutsideRegisteredProjectIsShownByAbsolutePath() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        projectRegistry.add(mockProject(projectRoot, "myproject"));
        registry.setProjectRegistry(projectRegistry);
        FileObject hosts = fileObject("/etc/hosts", false);
        FileObject etc = fileObject("/etc", true);

        assertEquals("/etc/hosts", registry.displayPath(hosts));
        assertEquals("/etc/", registry.displayPath(etc));
    }

    @Test
    void projectRootItselfFallsBackToAbsolutePath() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        projectRegistry.add(mockProject(projectRoot, "myproject"));
        registry.setProjectRegistry(projectRegistry);

        assertEquals(PROJECT_PATH, registry.displayPath(projectRoot));
    }

    @Test
    void withoutProjectRegistryDisplayPathIsAbsolute() {
        FileObject app = fileObject(PROJECT_PATH + "/src/App.java", false);

        assertEquals(PROJECT_PATH + "/src/App.java", registry.displayPath(app));
    }

    @Test
    void displayPathOfNullResourceIsEmpty() {
        assertEquals("", registry.displayPath(null));
    }

    @Test
    void revokeRemovesGrantLogsItAndMakesNoticePending() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        registry.grant(file1);
        registry.markNoticeDelivered();
        assertFalse(registry.isNoticePending());

        assertTrue(registry.revoke(file1));
        assertTrue(registry.isEmpty());
        assertTrue(registry.isNoticePending());
        assertEquals(1, registry.revokedLog().size());

        registry.markNoticeDelivered();
        assertFalse(registry.isNoticePending());
        assertTrue(registry.revokedLog().isEmpty());
    }

    @Test
    void revokeUnknownResourceReturnsFalse() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject unknown = fileWithParent(PROJECT_PATH + "/unknown.txt", projectRoot);

        assertFalse(registry.revoke(unknown));
        assertFalse(registry.revoke(null));
    }

    @Test
    void revokeByVirtualPathRemovesRootAndItsGrantsOnly() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject data = fileObject(PROJECT_PATH + "/data", true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        FileObject file4 = fileWithParent(PROJECT_PATH + "/data/file4.txt", data);
        registry.grant(file1);
        registry.grant(file4);

        String dataRoot = "/" + ResourceRegistry.virtualRootKey(data);
        assertEquals(1, registry.revokeByVirtualPath(dataRoot));

        assertTrue(registry.resolve(dataRoot + "/file4.txt").isEmpty());
        assertFalse(registry.isVirtualPath(dataRoot));
        // The grant under the project root stays.
        assertEquals(file1, registry.grantedResources().get(0).file());
    }

    @Test
    void revokeInsideProjectCascadesOnlyToGrantsInsideItsRoot() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject otherRoot = fileObject(OTHER_PATH, true);
        FileObject inside = fileWithParent(PROJECT_PATH + "/a.txt", projectRoot);
        FileObject outside = fileWithParent(OTHER_PATH + "/b.txt", otherRoot);
        registry.grant(inside);
        registry.grant(outside);

        assertEquals(1, registry.revokeInside(projectRoot));

        assertFalse(registry.isEmpty());
        assertEquals(1, registry.grantedResources().size());
        assertEquals(outside, registry.grantedResources().get(0).file());
    }

    @Test
    void revokingTheLastGrantPrunesUnusedVirtualRoots() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        registry.grant(file1);
        assertFalse(registry.grantedVirtualPaths().isEmpty());

        registry.revoke(file1);

        assertTrue(registry.grantedVirtualPaths().isEmpty());
    }

    @Test
    void grantedResourceDisplaysAsFileOrDirEntry() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        FileObject data = fileObject(PROJECT_PATH + "/data", true);
        registry.grant(file1);
        registry.grant(data);

        assertTrue(registry.grantedResources().stream()
                .allMatch(resource -> resource.toString().startsWith("file: ")
                        || resource.toString().startsWith("dir: ")));
    }

    @Test
    void grantedDisplayPathFollowsProjectRegistryChanges() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject src = fileObject(PROJECT_PATH + "/src", true);
        FileObject app = fileWithParent(PROJECT_PATH + "/src/App.java", src);
        Project project = mockProject(projectRoot, "myproject");

        GrantedResource granted = registry.grant(app);
        assertEquals(PROJECT_PATH + "/src/App.java", granted.displayPath());

        projectRegistry.add(project);
        registry.setProjectRegistry(projectRegistry);
        String safeName = ProjectRegistry.safeNameOf("myproject", projectRoot);
        assertEquals(safeName + "/src/App.java", granted.displayPath());
        assertEquals(safeName + "/src/App.java", registry.grantedDisplayPaths().get(0));

        projectRegistry.remove(project);
        assertEquals(PROJECT_PATH + "/src/App.java", granted.displayPath());

        projectRegistry.add(project);
        assertEquals(safeName + "/src/App.java", granted.displayPath());
    }

    @Test
    void revokeInsideAlsoRevokesTheProjectRootGrant() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject otherRoot = fileObject(OTHER_PATH, true);
        FileObject inside = fileWithParent(PROJECT_PATH + "/a.txt", projectRoot);
        FileObject outside = fileWithParent(OTHER_PATH + "/b.txt", otherRoot);
        registry.grant(projectRoot);
        registry.grant(inside);
        registry.grant(outside);

        assertEquals(2, registry.revokeInside(projectRoot));

        assertEquals(1, registry.grantedResources().size());
        assertEquals(outside, registry.grantedResources().get(0).file());
    }

}
