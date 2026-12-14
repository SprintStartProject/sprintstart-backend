package com.sprintstart.sprintstartbackend.interview.service

/**
 * What the agent says first.
 *
 * Fixed text rather than a model call, so that starting an interview costs nothing and the leaver reads, before
 * they say anything, what the interview is for and where their words go.
 */
internal const val INTERVIEW_GREETING =
    "Hi, and thank you for taking the time. I will ask about places in the project that only you may fully " +
        "understand: why a value is what it is, what a warning comment protects against, which manual steps " +
        "nobody wrote down.\n\n" +
        "Before I ask, I check what the project's records already say, so you are not asked what is written " +
        "down. What you confirm is kept for the people who take over your work. Your messages are processed by " +
        "the AI model provider this project is configured with.\n\n" +
        "You can stop at any time and continue later. Tell me when you are ready."
