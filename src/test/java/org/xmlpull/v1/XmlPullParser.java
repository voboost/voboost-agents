package org.xmlpull.v1;

/**
 * Test-only mirror of the platform XML pull parser interface. The JVM test runtime keeps only
 * the android/** contents of android.jar, but resolving {@link android.content.res.Resources}
 * member signatures loads this interface through XmlResourceParser, so probes need it present.
 */
public interface XmlPullParser {

    int START_DOCUMENT = 0;

    int START_TAG = 2;

    int TEXT = 4;

    int END_TAG = 15;

    int END_DOCUMENT = 1;

    void setInput(java.io.Reader in) throws XmlPullParserException;

    void setInput(java.io.InputStream inputStream, String inputEncoding)
            throws XmlPullParserException;

    int next() throws XmlPullParserException, java.io.IOException;

    int nextTag() throws XmlPullParserException, java.io.IOException;

    String nextText() throws XmlPullParserException, java.io.IOException;

    int getEventType() throws XmlPullParserException;

    String getName();

    String getText();

    int getDepth();

    int getAttributeCount();

    String getAttributeValue(String namespace, String name);
}
