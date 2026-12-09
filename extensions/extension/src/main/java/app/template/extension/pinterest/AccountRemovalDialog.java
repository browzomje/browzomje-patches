package app.browzomje.extension.pinterest;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Host Pinterest's actual Gestalt modal, preserving its typography, theme and buttons. */
final class AccountRemovalDialog {
    private AccountRemovalDialog() {}

    static void show(Context context, Runnable confirmed) {
        Dialog dialog = new Dialog(context);
        try {
            Class<?> modalType = Class.forName("com.pinterest.gestalt.modalAlert.GestaltModalAlert");
            Class<?> stateType = Class.forName("com.pinterest.gestalt.modalAlert.b");
            Object modal = modalType.getConstructor(Context.class, android.util.AttributeSet.class)
                    .newInstance(context, null);
            Method reader = null, renderer = null;
            for (Method method : modalType.getDeclaredMethods()) {
                if (method.getParameterCount() == 0 && method.getReturnType() == stateType) reader = method;
                if (method.getParameterCount() == 1 && method.getParameterTypes()[0] == stateType
                        && method.getReturnType() == void.class) renderer = method;
            }
            if (reader == null || renderer == null) throw new NoSuchMethodException("Gestalt modal state");
            Object defaults = reader.invoke(modal);
            Constructor<?> plain = modalType.getField("p").get(null).getClass().getConstructor(String.class);
            Constructor<?> constructor = null;
            for (Constructor<?> candidate : stateType.getConstructors()) {
                if (candidate.getParameterTypes().length == 11) constructor = candidate;
            }
            if (constructor == null) throw new NoSuchMethodException("Gestalt modal display state");
            int cancelId = context.getResources().getIdentifier("cancel", "string", context.getPackageName());
            int removeId = context.getResources().getIdentifier("remove", "string", context.getPackageName());
            if (cancelId == 0 || removeId == 0) throw new IllegalStateException("Missing native action label");
            Object state = constructor.newInstance(
                    plain.newInstance(MorpheStrings.get("account_remove_title")),
                    plain.newInstance(MorpheStrings.get("account_remove_message")),
                    plain.newInstance(context.getString(removeId)), true,
                    plain.newInstance(context.getString(cancelId)),
                    stateType.getField("f").get(defaults), stateType.getField("g").get(defaults), false,
                    stateType.getField("i").get(defaults), false, 1);
            renderer.invoke(modal, state);
            Class<?> callback = Class.forName("kotlin.jvm.functions.Function1");
            modalType.getField("a").set(modal, action(callback, () -> {
                dialog.dismiss();
                confirmed.run();
            }));
            modalType.getField("b").set(modal, action(callback, dialog::dismiss));
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView((View) modal);
            dialog.show();
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                float density = context.getResources().getDisplayMetrics().density;
                window.setLayout(Math.min(context.getResources().getDisplayMetrics().widthPixels
                        - Math.round(48 * density), Math.round(560 * density)), ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            dialog.dismiss();
            PinterestUtils.showNativeToast(context, MorpheStrings.get("account_remove_failed"));
        }
    }

    private static Object action(Class<?> callback, Runnable action) {
        return Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback}, (proxy, method, args) -> {
            if (method.getName().equals("invoke")) {
                action.run();
                return Class.forName("kotlin.Unit").getField("a").get(null);
            }
            if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
            if (method.getName().equals("equals")) return proxy == args[0];
            return null;
        });
    }
}
