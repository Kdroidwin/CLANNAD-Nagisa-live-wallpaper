package jp.co.prot.wallpaper.nagisa;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Calls the original Google Play LVL implementation retained in the supplied APK. */
final class LicenseGate {
    private static final String TAG = "NagisaLicense";
    private static final String PUBLIC_KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAjnf6qU+AyYxY/PO/Xws2CqiQnRWmQqWeVrUdXRs/NjQhu2STlzOEsEcHQe9QMtXR+SAtDWYgC9ICcmon3VEQMG9iSCtzq29fOeLJ/5V9/i74Lg5WYwqop8m/6aUHNa3Z7YVF/V8xr8nZYcXbUGtqvZ1op+E4hWKppVnFOho+///Rc17p3vgYymxn2iRfsTd7cHhWEjoZs54oyOB9dU4birN7ngGauAjGJXcOhZVFbp3rNwg27Qep4MR+N6MoFhcqJM/DQZaY1A9omAMEbtamL0YnZd6zRaV4Z+54cmedolTR+4XwSNU7oS2zZrCPx7lIkJS8If3RJq3mhVi89NVjiQIDAQAB";
    private static final Object LOCK = new Object();
    private static Object checker;
    private static volatile boolean granted;

    private LicenseGate() {}

    static boolean checkAndRequest(Context context) {
        synchronized (LOCK) {
            try {
                ensureChecker(context);
                Method check = checker.getClass().getMethod("b", Context.class);
                check.invoke(checker, context.getApplicationContext());
                Field state = checker.getClass().getField("b");
                granted = state.getInt(checker) == 1;
                return granted;
            } catch (ReflectiveOperationException | IllegalArgumentException error) {
                Log.e(TAG, "Original Play license check could not run", error);
                return false;
            }
        }
    }

    /** Verifies the legacy stored grant without trying to open UI from a wallpaper Engine. */
    static boolean checkStoredGrant(Context context) {
        synchronized (LOCK) {
            if (granted) return true;
            try {
                ensureChecker(context);
                Method verifyStored = checker.getClass().getSuperclass()
                        .getDeclaredMethod("d", Context.class);
                verifyStored.setAccessible(true);
                verifyStored.invoke(checker, context.getApplicationContext());
                Field state = checker.getClass().getField("b");
                granted = state.getInt(checker) == 1;
                return granted;
            } catch (ReflectiveOperationException | IllegalArgumentException error) {
                Log.e(TAG, "Original stored license grant could not be verified", error);
                return false;
            }
        }
    }

    static boolean isGranted() {
        return granted;
    }

    static boolean retry(Context context) {
        synchronized (LOCK) {
            checker = null;
            granted = false;
        }
        return checkAndRequest(context);
    }

    private static void ensureChecker(Context context) throws ReflectiveOperationException {
        if (checker != null) return;
        Class<?> checkerClass = Class.forName("jp.co.prot.livewplib.license.k");
        Constructor<?> constructor = checkerClass.getConstructor(String.class, String.class);
        checker = constructor.newInstance(PUBLIC_KEY, context.getPackageName());
    }
}
