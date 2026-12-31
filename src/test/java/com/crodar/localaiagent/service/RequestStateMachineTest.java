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

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestStateMachineTest {

    @Test
    void completesNormallyAndReturnsToIdle() {
        RequestStateMachine machine = new RequestStateMachine();
        assertEquals(RequestStateMachine.State.IDLE, machine.getState());
        assertEquals(RequestStateMachine.State.STARTING, machine.transition(RequestStateMachine.Event.START));
        assertEquals(RequestStateMachine.State.RUNNING, machine.transition(RequestStateMachine.Event.STARTED));
        assertEquals(RequestStateMachine.State.COMPLETING, machine.transition(RequestStateMachine.Event.COMPLETED));
        assertTrue(machine.canReturnToIdle());
        assertEquals(RequestStateMachine.State.IDLE, machine.transition(RequestStateMachine.Event.RETURN_TO_IDLE));
        assertFalse(machine.canReturnToIdle());
    }

    @Test
    void handlesErrorsAndUserCancellationSeparately() {
        RequestStateMachine errorMachine = new RequestStateMachine();
        errorMachine.transition(RequestStateMachine.Event.START);
        errorMachine.transition(RequestStateMachine.Event.STARTED);
        assertEquals(RequestStateMachine.State.ERROR_FINISHING,
                errorMachine.transition(RequestStateMachine.Event.FAILED));
        assertEquals(RequestStateMachine.State.IDLE,
                errorMachine.transition(RequestStateMachine.Event.RETURN_TO_IDLE));

        RequestStateMachine terminationMachine = new RequestStateMachine();
        terminationMachine.transition(RequestStateMachine.Event.START);
        terminationMachine.transition(RequestStateMachine.Event.STARTED);
        assertEquals(RequestStateMachine.State.CANCELLING,
                terminationMachine.transition(RequestStateMachine.Event.USER_CANCELLED));
        assertEquals(RequestStateMachine.State.IDLE,
                terminationMachine.transition(RequestStateMachine.Event.RETURN_TO_IDLE));
    }

    @Test
    void handlesFailureDuringStartAndIgnoresInvalidEvents() {
        RequestStateMachine machine = new RequestStateMachine();
        assertEquals(RequestStateMachine.State.IDLE,
                machine.transition(RequestStateMachine.Event.COMPLETED));
        machine.transition(RequestStateMachine.Event.START);
        assertEquals(RequestStateMachine.State.ERROR_FINISHING,
                machine.transition(RequestStateMachine.Event.FAILED));
        assertEquals(RequestStateMachine.State.ERROR_FINISHING,
                machine.transition(RequestStateMachine.Event.COMPLETED));
        assertEquals(RequestStateMachine.State.IDLE,
                machine.transition(RequestStateMachine.Event.RETURN_TO_IDLE));
    }
}
