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
package com.crodar.localaiagent.service.toolchain.validation;

/**
 * Outcome of validating a single file with the IDE parsing API.
 *
 * <p>The status separates "checked and clean" from "not checked at all", so a
 * missing parser can never be mistaken for a valid file.</p>
 *
 * @author Danil
 */
public enum ValidationStatus {

    /** At least one parser ran, provided diagnostics and found no problems. */
    VALID,

    /** At least one parser ran and reported problems. */
    ERRORS,

    /** No parser (or no source group) handled the file: nothing was checked. */
    NOT_VALIDATED,

    /** The file was parsed, but no parser result provided diagnostics. */
    NO_DIAGNOSTICS,

    /** Parsing itself failed; the problems hold the failure descriptions. */
    FAILED
}