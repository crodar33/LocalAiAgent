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

import java.util.Objects;

/**
 * State machine for a single agent request lifecycle.
 *
 * <p>Instances are confined to the Swing event dispatch thread by the UI
 * component. Events that are invalid for the current state are ignored.</p>
 */
public final class RequestStateMachine {

    public enum State {
        IDLE,
        STARTING,
        RUNNING,
        COMPLETING,
        ERROR_FINISHING,
        CANCELLING
    }

    public enum Event {
        START,
        STARTED,
        COMPLETED,
        FAILED,
        USER_CANCELLED,
        RETURN_TO_IDLE
    }

    private State state = State.IDLE;

    /**
     * @return current lifecycle state
     */
    public State getState() {
        return state;
    }

    /**
     * Applies an event if it is valid for the current state.
     *
     * @param event lifecycle event
     * @return resulting state
     */
    public State transition(Event event) {
        Objects.requireNonNull(event, "event");
        switch (state) {
            case IDLE -> {
                if (event == Event.START) {
                    state = State.STARTING;
                }
            }
            case STARTING -> {
                switch (event) {
                    case STARTED -> state = State.RUNNING;
                    case COMPLETED -> state = State.COMPLETING;
                    case FAILED -> state = State.ERROR_FINISHING;
                    default -> {
                        // Ignore events that are not valid in STARTING.
                    }
                }
            }
            case RUNNING -> {
                switch (event) {
                    case COMPLETED -> state = State.COMPLETING;
                    case FAILED -> state = State.ERROR_FINISHING;
                    case USER_CANCELLED -> state = State.CANCELLING;
                    default -> {
                        // Ignore events that are not valid in RUNNING.
                    }
                }
            }
            case COMPLETING, ERROR_FINISHING, CANCELLING -> {
                if (event == Event.RETURN_TO_IDLE) {
                    state = State.IDLE;
                }
            }
            default -> {
                // All enum states are handled above.
            }
        }
        return state;
    }

    /**
     * @return whether the current request can be finalized and the machine can return to IDLE
     */
    public boolean canReturnToIdle() {
        return state == State.COMPLETING
                || state == State.ERROR_FINISHING
                || state == State.CANCELLING;
    }
}
