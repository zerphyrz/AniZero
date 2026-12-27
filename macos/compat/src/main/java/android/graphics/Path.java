package android.graphics;

import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

public class Path {
    final Path2D.Float shape = new Path2D.Float();

    public Path() {}

    public Path(Path other) {
        shape.append(other.shape, false);
    }

    /** Lines can start without a first point here. */
    private void start() {
        if (shape.getCurrentPoint() == null) shape.moveTo(0, 0);
    }

    public void moveTo(float x, float y) {
        shape.moveTo(x, y);
    }

    public void rMoveTo(float x, float y) {
        start();
        Point2D from = shape.getCurrentPoint();
        shape.moveTo(from.getX() + x, from.getY() + y);
    }

    public void lineTo(float x, float y) {
        start();
        shape.lineTo(x, y);
    }

    public void rLineTo(float x, float y) {
        start();
        Point2D from = shape.getCurrentPoint();
        shape.lineTo(from.getX() + x, from.getY() + y);
    }

    public void quadTo(float x1, float y1, float x2, float y2) {
        start();
        shape.quadTo(x1, y1, x2, y2);
    }

    public void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3) {
        start();
        shape.curveTo(x1, y1, x2, y2, x3, y3);
    }

    public void close() {
        if (shape.getCurrentPoint() != null) shape.closePath();
    }

    public void reset() {
        shape.reset();
    }

    public void rewind() {
        reset();
    }

    public boolean isEmpty() {
        return shape.getCurrentPoint() == null;
    }
}
