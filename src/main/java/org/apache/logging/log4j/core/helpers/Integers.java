/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache license, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the license for the specific language governing permissions and
 * limitations under the license.
 */
package org.apache.logging.log4j.core.helpers;

/**
 * Compatibility shim for Minecraft 1.7.10 classes (e.g. TwitchStream) whose
 * bytecode references Log4j 2.0-beta9's {@code core.helpers.Integers}.
 * Log4j 2.3.1 moved this helper to {@code core.util.Integers}; providing this
 * class avoids NoClassDefFoundError while keeping the Java 6-compatible
 * security fixes of Log4j 2.3.1.
 */
public class Integers
{
    public static int parseInt(String s, int defaultValue)
    {
        return s == null || s.length() == 0 ? defaultValue : Integer.parseInt(s);
    }

    public static int parseInt(String s)
    {
        return parseInt(s, 0);
    }
}
