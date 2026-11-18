package android.graphics;

public class Rect {
    public int left, top, right, bottom;

    public Rect() {}

    public Rect(int l, int t, int r, int b) {
        left = l;
        top = t;
        right = r;
        bottom = b;
    }

    public Rect(Rect r) {
        this(r.left, r.top, r.right, r.bottom);
    }

    public int width() {
        return right - left;
    }

    public int height() {
        return bottom - top;
    }

    public boolean isEmpty() {
        return width() <= 0 || height() <= 0;
    }

    public boolean contains(Rect r) {
        return left <= r.left && top <= r.top && right >= r.right && bottom >= r.bottom;
    }

    public String toShortString() {
        return left + "," + top + "," + right + "," + bottom;
    }

    public boolean equals(Object x) {
        if (!(x instanceof Rect)) return false;
        Rect r = (Rect) x;
        return left == r.left && top == r.top && right == r.right && bottom == r.bottom;
    }

    public int hashCode() {
        return left * 31 + top * 17 + right * 7 + bottom;
    }
}
