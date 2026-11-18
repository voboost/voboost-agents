package android.os;

public class ServiceManager {
    public static Object owner;

    public static Object getService(String name) {
        return owner;
    }
}
