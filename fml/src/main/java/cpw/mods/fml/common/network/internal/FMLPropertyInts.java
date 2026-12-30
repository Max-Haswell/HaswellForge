/*
 * Forge Mod Loader
 * Copyright (c) 2012-2013 cpw.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the GNU Lesser Public License v2.1
 * which accompanies this distribution, and is available at
 * http://www.gnu.org/licenses/old-licenses/gpl-2.0.html
 */

package cpw.mods.fml.common.network.internal;

import com.google.common.primitives.Ints;

/**
 * Parses integer system properties with a fallback default.
 *
 * Replaces {@code org.apache.logging.log4j.core.helpers.Integers} so FML does not
 * depend on Log4j-core internal classes (which moved between Log4j versions).
 */
public final class FMLPropertyInts
{
    private FMLPropertyInts()
    {
    }

    public static int parseInt(String property, int defaultValue)
    {
        Integer value = Ints.tryParse(System.getProperty(property));
        return value != null ? value.intValue() : defaultValue;
    }
}
