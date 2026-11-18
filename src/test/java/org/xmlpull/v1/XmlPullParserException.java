package org.xmlpull.v1;

/**
 * Test-only mirror of the platform exception type referenced by
 * {@link android.content.res.Resources} member signatures; the JVM test runtime keeps only the
 * android/** contents of android.jar, so this type must exist for method resolution.
 */
public class XmlPullParserException extends Exception {

    private static final long serialVersionUID = 1L;

    public XmlPullParserException(String detail) {
        super(detail);
    }
}
