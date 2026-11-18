package com.qinggan.util.debug;

/**
 * OEM slice constant class carried from the retained A09 CN 6.0.3 origin
 * (QGIME b4ed93c09a9a, CommandExecution.java); stage 031 keeps only the
 * COMMAND_LINE_END constant the extracted EnglishInputProcessor.processKey
 * body needs, with the same origin definition ("\n").
 */
public final class CommandExecution {
    public static final String COMMAND_LINE_END = "\n";

    private CommandExecution() {}
}
