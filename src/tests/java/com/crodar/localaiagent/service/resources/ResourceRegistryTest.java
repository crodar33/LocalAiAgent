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
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * Unit tests for {@link ResourceRegistry}: virtual-root grouping by common
 * ancestor, segment-based virtual path matching and display path formatting.
 *
 * <p>File objects are mocked; {@link FileUtil} is static-mocked so that
 * hashing always falls back to the logical path and stays deterministic.</p>
 *
 * @author Danil
 */
class ResourceRegistryTest {

    private static final String PROJECT_PATH = "/home/u/myproject";
    private static final String OTHER_PATH = "/home/u/other";

    private MockedStatic<FileUtil> fileUtilMock;
    private ResourceRegistry registry;

    @BeforeEach
    void setUp() {
        // FileUtil.toFile is used only to hash physical paths. Mocked file
        // objects have no physical file, so the registry falls back to the
        // logical path, which keeps hashes deterministic in tests.
        fileUtilMock = mockStatic(FileUtil.class);
        registry = new ResourceRegistry();
    }

    @AfterEach
    void tearDown() {
        fileUtilMock.close();
    }

    private static FileObject fileObject(String path, boolean folder) {
        FileObject fo = mock(FileObject.class);
        when(fo.getPath()).thenReturn(path);
        when(fo.isFolder()).thenReturn(folder);
        when(fo.isValid()).thenReturn(true);
        return fo;
    }

    private static FileObject fileWithParent(String path, FileObject parent) {
        FileObject fo = fileObject(path, false);
        when(fo.getParent()).thenReturn(parent);
        return fo;
    }

    @Test
    void resourcesSharingAncestorFolderShareVirtualRoot() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject data = fileObject(PROJECT_PATH + "/data", true);
        FileObject file1 = fileWithParent(PROJECT_PATH + "/file1.txt", projectRoot);
        FileObject file4 = fileWithParent(PROJECT_PATH + "/data/file4.txt", data);

        registry.grant(file1);
        registry.grant(file4);

        assertEquals(1, registry.grantedVirtualPaths().size());
        String root = registry.grantedVirtualPaths().get(0);
        assertEquals("/" + ResourceRegistry.virtualRootKey(projectRoot), root);
        assertTrue(root.startsWith("/" + ResourceRegistry.VIRTUAL_ROOT_PREFIX));
        assertFalse(registry.isEmpty());

        assertEquals(file1, registry.resolve(root + "/file1.txt").orElseThrow());
        assertEquals(data, registry.resolve(root + "/data").orElseThrow());
        assertEquals(file4, registry.resolve(root + "/data/file4.txt").orElseThrow());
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
        String key = root.substring(1);

        // "/tmp<hash>9" must not be treated as "/tmp<hash>" plus a child.
        assertFalse(registry.isVirtualPath(root + "9/b.txt"));
        assertTrue(registry.resolve(root + "9/b.txt").isEmpty());
        // The bare prefix without the hash is not a granted root either.
        assertFalse(registry.isVirtualPath("/" + ResourceRegistry.VIRTUAL_ROOT_PREFIX + "/b.txt"));
        assertTrue(registry.resolve("/" + ResourceRegistry.VIRTUAL_ROOT_PREFIX + "/b.txt").isEmpty());
        assertFalse(key.isEmpty());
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
        assertTrue(registry.resolve("/tmp00000000/a.txt").isEmpty());
        assertTrue(registry.resolve(registry.grantedVirtualPaths().isEmpty() ? "/tmp00000000" : "/x").isEmpty());
        assertFalse(registry.isVirtualPath("/tmp00000000"));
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
    void displayPathInsideProjectIsRelativeWithProjectName() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject app = fileObject(PROJECT_PATH + "/src/main/App.java", false);

        assertEquals("myproject/src/main/App.java",
                ResourceRegistry.displayPathOf(app, projectRoot, "myproject"));
    }

    @Test
    void displayPathForFolderEndsWithSlash() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject src = fileObject(PROJECT_PATH + "/src", true);

        assertEquals("myproject/src/", ResourceRegistry.displayPathOf(src, projectRoot, "myproject"));
    }

    @Test
    void blankProjectNameYieldsRelativePathOnly() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject app = fileObject(PROJECT_PATH + "/src/App.java", false);

        assertEquals("src/App.java", ResourceRegistry.displayPathOf(app, projectRoot, " "));
    }

    @Test
    void resourceOutsideProjectIsShownByAbsolutePath() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);
        FileObject hosts = fileObject("/etc/hosts", false);
        FileObject etc = fileObject("/etc", true);

        assertEquals("/etc/hosts", ResourceRegistry.displayPathOf(hosts, projectRoot, "myproject"));
        assertEquals("/etc/", ResourceRegistry.displayPathOf(etc, projectRoot, "myproject"));
    }

    @Test
    void projectRootItselfFallsBackToAbsolutePath() {
        FileObject projectRoot = fileObject(PROJECT_PATH, true);

        assertEquals(PROJECT_PATH + "/", ResourceRegistry.displayPathOf(projectRoot, projectRoot, "myproject"));
    }

    @Test
    void withoutProjectDisplayPathIsAbsolute() {
        FileObject app = fileObject(PROJECT_PATH + "/src/App.java", false);

        assertEquals(PROJECT_PATH + "/src/App.java", ResourceRegistry.displayPathOf(app, null, null));
    }

    @Test
    void displayPathOfNullResourceIsEmpty() {
        assertEquals("", ResourceRegistry.displayPathOf(null, null, null));
    }
}
