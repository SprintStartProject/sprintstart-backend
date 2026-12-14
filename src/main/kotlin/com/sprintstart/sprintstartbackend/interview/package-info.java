/**
 * The exit interview: who is leaving and when, the conversation a leaving member has with an agent, and the
 * answers they confirm. It reads the evidence of the offboarding module and runs the assistant's agent loop,
 * and nothing depends on it.
 */
@ApplicationModule(
        allowedDependencies = {
                "shared :: ids", "shared :: shared", "offboarding :: api", "user :: api", "assistant :: api"
        }
)
package com.sprintstart.sprintstartbackend.interview;

import org.springframework.modulith.ApplicationModule;
