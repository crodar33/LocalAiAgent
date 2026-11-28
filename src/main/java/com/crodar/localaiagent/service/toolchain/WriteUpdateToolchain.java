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
package com.crodar.localaiagent.service.toolchain;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import org.openide.filesystems.FileUtil;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public class WriteUpdateToolchain extends AbstractToolchain {

    @Tool("Create folder")
    public String createFolder(@P("path to folder") String path) {
        if (activeProject == null) {
            return "No open project";
        }
        if (path.contains("..")) {
            return "Invalid path: '..' is not allowed.";
        }
        try {
            FileUtil.createFolder(activeProject.getProjectDirectory(), path);
            return "Folder was created %s".formatted(path);
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
            return "Can't create foldeer %s\n%s".formatted(path, ex.getMessage());
        }
    }

    @Tool("Create file")
    public String createFile(@P("path to file") String path) {
        if (activeProject == null) {
            return "No open project";
        }
        if (path.contains("..")) {
            return "Invalid path: '..' is not allowed.";
        }
        try {
            var file = activeProject.getProjectDirectory().getFileObject(path);
            if (file != null && file.isValid()) {
                return "File %s already exist".formatted(path);
            }
            FileUtil.createData(activeProject.getProjectDirectory(), path);
            return "File was created %s".formatted(path);
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
            return "Can't create file %s\n%s".formatted(path, ex.getMessage());
        }
    }

    @Tool("Create file and write data")
    public String writeFile(@P("path to file") String path, @P("file content") String data) {
        if (activeProject == null) {
            return "No open project";
        }
        if (path.contains("..")) {
            return "Invalid path: '..' is not allowed.";
        }
        try {
            var file = activeProject.getProjectDirectory().getFileObject(path);
            if (file != null && file.isValid()) {
                return "File %s already exist. Use `replaceInFile`, `insertAtLine`, `appendToFile` etc".formatted(path);
            }
            file = FileUtil.createData(activeProject.getProjectDirectory(), path);
            file.getOutputStream().write(data.getBytes());
            return "File %s was created and %d bytes was written".formatted(path, data.length());
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
            return "Can't create file %s\n%s".formatted(path, ex.getMessage());
        }
    }

//    @Tool("Read file in project")
//    public String applyPatch(@P("path to requestd file") String path) {
//        throw new NotImplementedException();
//    }
    @Tool("Replace lines in the file")
    public String replaceInFile(
            @P("path to file") String path,
            @P("start line") int start,
            @P("end line") int end,
            @P("data that will be replaced from start line to the end line") String newStrings
    ) {
        try {
            if (activeProject == null) {
                return "No open project";
            }
            if (path.contains("..")) {
                return "Invalid path: '..' is not allowed.";
            }
            var file = activeProject.getProjectDirectory().getFileObject(path);
            if (file == null || !file.isValid()) {
                return "File %s isn't exist".formatted(path);
            }
            var lines = file.asLines();
            if (start < 1 || end > lines.size() || start > end) {
                return "Wrong lines range";
            }

            List<String> result = new ArrayList<>();
            result.addAll(lines.subList(0, start - 1));
            result.add(newStrings);
            result.addAll(lines.subList(end, lines.size()));

            OutputStream os = file.getOutputStream();
            for (String line : result) {
                os.write(line.getBytes());
                os.write("\n".getBytes());
            }
            os.close();
            return "Linse from %d to %d was replaced in file %s".formatted(start, end, path);
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
            return "Can't write file %s\n%s".formatted(path, ex.getMessage());
        }
    }

    @Tool("Insert text after line")
    public String insertAtLine(
            @P("path to file") String path,
            @P("line") int line,
            @P("data that will be inserted to line") String newStrings
    ) {
        return replaceInFile(path, line, line, newStrings);
    }

    @Tool("Remove lines from file")
    public String deleteLines(
            @P("path to file") String path,
            @P("start line") int start,
            @P("end line") int end
    ) {
        return replaceInFile(path, start, end, "");
    }

    @Tool("Append data to file")
    public String appendToFile(
            @P("path to file") String path,
            @P("data that will be added to file") String newStrings
    ) {
        if (activeProject == null) {
            return "No open project";
        }
        if (path.contains("..")) {
            return "Invalid path: '..' is not allowed.";
        }
        try {
            var file = activeProject.getProjectDirectory().getFileObject(path);
            if (file == null || !file.isValid()) {
                return "File %s isn't exist".formatted(path);
            }
            var lines = file.asLines();
            OutputStream os = file.getOutputStream();
            for (String line : lines) {
                os.write(line.getBytes());
                os.write("\n".getBytes());
            }
            os.write(newStrings.getBytes());
            os.close();
            return "Linse was added to file %s".formatted(path);
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
            return "Can't write file %s\n%s".formatted(path, ex.getMessage());
        }
    }
}
