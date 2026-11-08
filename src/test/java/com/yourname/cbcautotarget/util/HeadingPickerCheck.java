package com.yourname.cbcautotarget.util;

/** Самопроверка выбора курса: скомпилировать с HeadingPicker и запустить с -ea (без фреймворков). */
public final class HeadingPickerCheck {
    public static void main(String[] a) {
        // чисто: идём прямо на цель
        assert HeadingPicker.pick(y -> 10, 0, 10, 1).offsetDeg() == 0;
        // «дерево» в секторе -30..+30° от цели: обходим ближайшим свободным курсом, сторона — по prefSign
        java.util.function.DoubleUnaryOperator tree = y -> Math.abs(y) <= 30 ? 2 : 10;
        assert HeadingPicker.pick(tree, 0, 10, 1).offsetDeg() == 40;
        assert HeadingPicker.pick(tree, 0, 10, -1).offsetDeg() == -40;
        // всё перекрыто: берём курс с наибольшим пробегом (здесь +100°), а не идём в стену
        java.util.function.DoubleUnaryOperator wall = y -> y == 100 ? 5 : 1;
        assert HeadingPicker.pick(wall, 0, 10, 1).offsetDeg() == 100;
        // тупик без лучшего варианта: остаёмся на курсе цели
        assert HeadingPicker.pick(y -> 1, 0, 10, 1).offsetDeg() == 0;
        System.out.println("HeadingPickerCheck OK");
    }
}
