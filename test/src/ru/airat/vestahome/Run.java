package ru.airat.vestahome;

/** Запуск всех проверок или только названных: run.sh pip car */
public class Run {
    public static void main(String[] a) {
        org.junit.runner.JUnitCore j = new org.junit.runner.JUnitCore();
        j.addListener(new org.junit.internal.TextListener(System.out));
        boolean ok = true;
        if (a.length == 0) ok = j.run(ShotTest.class).wasSuccessful();
        for (String m : a) ok &= j.run(org.junit.runner.Request.method(ShotTest.class, m)).wasSuccessful();
        System.exit(ok ? 0 : 1);
    }
}
