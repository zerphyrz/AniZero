package android.content.res;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** The events have the numbers of XmlPullParser. */
public final class XmlResourceParser {
    private final XMLStreamReader reader;
    private int event = 0;

    XmlResourceParser(InputStream stream) {
        try {
            reader = XMLInputFactory.newDefaultFactory().createXMLStreamReader(stream);
        } catch (XMLStreamException e) {
            throw new UncheckedIOException(new IOException(e));
        }
    }

    public int getEventType() {
        return event;
    }

    public int next() throws IOException {
        try {
            event = switch (reader.next()) {
                case XMLStreamReader.START_ELEMENT -> 2;
                case XMLStreamReader.END_ELEMENT -> 3;
                case XMLStreamReader.END_DOCUMENT -> 1;
                default -> 4;
            };
            return event;
        } catch (XMLStreamException e) {
            throw new IOException(e);
        }
    }

    public String getName() {
        return reader.getLocalName();
    }

    public int getAttributeCount() {
        return reader.getAttributeCount();
    }

    public String getAttributeName(int index) {
        return reader.getAttributeLocalName(index);
    }

    public String getAttributeValue(int index) {
        return reader.getAttributeValue(index);
    }
}
