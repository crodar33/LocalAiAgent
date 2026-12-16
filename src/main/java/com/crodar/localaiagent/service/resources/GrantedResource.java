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

import org.openide.filesystems.FileObject;

/**
 * A resource granted by the user to the agent, as stored in the
 * {@link ResourceRegistry}: the granted file together with its readable
 * display path for the UI list (never {@code FileObject.toString()}) and
 * its virtual root (for example {@code /tmp1a2b3c4d}) used by the toolchain
 * path resolution and the system message notice.
 *
 * @param file        granted file or folder
 * @param displayPath readable path shown in the added-files list
 * @param virtualRoot virtual root of the resource, leading slash included
 * @author Danil
 */
public record GrantedResource(FileObject file, String displayPath, String virtualRoot) {

}