/*
 * Forge Mod Loader
 * Copyright (c) 2012-2013 cpw.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the GNU Lesser Public License v2.1
 * which accompanies this distribution, and is available at
 * http://www.gnu.org/licenses/old-licenses/gpl-2.0.html
 *
 * Contributors:
 *     cpw - implementation
 */

package cpw.mods.fml.common;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.cert.Certificate;

public class CertificateHelper {

    private static final String HEXES = "0123456789abcdef";

    /**
     * Computes the legacy SHA-1 certificate fingerprint.
     *
     * @deprecated SHA-1 is collision-prone; use {@link #getSha256Fingerprint(Certificate)}
     *             for new signature lists. Kept for compatibility with existing
     *             hardcoded FML/Minecraft certificate pins and mod signature data.
     */
    @Deprecated
    public static String getFingerprint(Certificate certificate)
    {
        return fingerprint(certificate, "SHA-1");
    }

    /**
     * Computes the SHA-256 certificate fingerprint for new signature checks.
     */
    public static String getSha256Fingerprint(Certificate certificate)
    {
        return fingerprint(certificate, "SHA-256");
    }

    /**
     * @deprecated Use {@link #getSha256Fingerprint(ByteBuffer)} for new fingerprint data.
     */
    @Deprecated
    public static String getFingerprint(ByteBuffer buffer)
    {
        return fingerprint(buffer, "SHA-1");
    }

    public static String getSha256Fingerprint(ByteBuffer buffer)
    {
        return fingerprint(buffer, "SHA-256");
    }

    private static String fingerprint(Certificate certificate, String algorithm)
    {
        if (certificate == null)
        {
            return "NO VALID CERTIFICATE FOUND";
        }
        try
        {
            MessageDigest md = MessageDigest.getInstance(algorithm);
            md.update(certificate.getEncoded());
            return hexify(md.digest());
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private static String fingerprint(ByteBuffer buffer, String algorithm)
    {
        try
        {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            // duplicate() so the caller's buffer position is not consumed
            digest.update(buffer.duplicate());
            return hexify(digest.digest());
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private static String hexify(byte[] chksum)
    {
        final StringBuilder hex = new StringBuilder( 2 * chksum.length );
        for ( final byte b : chksum ) {
          hex.append(HEXES.charAt((b & 0xF0) >> 4))
             .append(HEXES.charAt((b & 0x0F)));
        }
        return hex.toString();
    }
}
