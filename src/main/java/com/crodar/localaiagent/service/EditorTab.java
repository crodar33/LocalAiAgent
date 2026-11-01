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
package com.crodar.localaiagent.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.openide.cookies.OpenCookie;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;

/**
 *
 * @author Danil
 */
public class EditorTab {

    public static void opentNewTab(String text) throws IOException {
        opentNewTab(text, "");
    }

    public static void opentNewTab(String text, String ext) throws IOException {
        var memoryFs = FileUtil.createMemoryFileSystem();
        var virtualFile = memoryFs.getRoot().createData("test" + System.nanoTime(), ext.isEmpty() ? "txt" : ext);
        try (OutputStream fileOS = virtualFile.getOutputStream()) {
            fileOS.write(text.getBytes(StandardCharsets.UTF_8));
        }
        var dataObject = DataObject.find(virtualFile);
        var openCookie = dataObject.getLookup().lookup(OpenCookie.class);
        openCookie.open();
    }
}
