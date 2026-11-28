package dojo.liftpasspricing;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Optional;

/** Regra de preço do passe, separada do HTTP. */
public class PriceCalculator {

    static final String NIGHT_PASS = "night";

    private static final int FREE_UNDER_AGE = 6;
    private static final int CHILD_UNDER_AGE = 15;
    private static final int SENIOR_OVER_AGE = 64;
    private static final int MONDAY_REDUCTION_PERCENT = 35;
    private static final double CHILD_DAY_FACTOR = 0.7;
    private static final double SENIOR_DAY_FACTOR = 0.75;
    private static final double SENIOR_NIGHT_FACTOR = 0.4;

    private final PriceDatabase database;

    public PriceCalculator(PriceDatabase database) {
        this.database = database;
    }

    /**
     * Calcula o preço do passe. Qualquer tipo cadastrado que não seja {@code night}
     * é cobrado como passe diurno.
     *
     * @param age idade, ou {@code null} se não foi informada
     * @param date dia de uso, ou {@code null} se não foi informado
     * @return o preço, ou vazio se o tipo de passe não estiver cadastrado
     */
    public Optional<Integer> calculate(String type, Integer age, LocalDate date) {
        return database.findBaseCost(type).map(baseCost -> price(type, baseCost, age, date));
    }

    private int price(String type, int baseCost, Integer age, LocalDate date) {
        if (age != null && age < FREE_UNDER_AGE) {
            return 0;
        }
        if (NIGHT_PASS.equals(type)) {
            return nightPrice(baseCost, age);
        }
        return dayPrice(baseCost, age, date);
    }

    private int nightPrice(int baseCost, Integer age) {
        // Sem idade o passe noturno sai de graça. É o comportamento herdado do legado e foi mantido.
        if (age == null) {
            return 0;
        }
        if (age > SENIOR_OVER_AGE) {
            return roundUp(baseCost * SENIOR_NIGHT_FACTOR);
        }
        return baseCost;
    }

    private int dayPrice(int baseCost, Integer age, LocalDate date) {
        // TODO apply reduction for others
        // O TODO veio do legado: crianças de 6 a 14 anos não recebem o desconto de segunda.
        // Não sabemos se é regra ou esquecimento, então o comportamento foi mantido até o negócio decidir.
        if (age != null && age < CHILD_UNDER_AGE) {
            return roundUp(baseCost * CHILD_DAY_FACTOR);
        }
        double ageFactor = age != null && age > SENIOR_OVER_AGE ? SENIOR_DAY_FACTOR : 1;
        return roundUp(baseCost * ageFactor * (1 - mondayReductionPercent(date) / 100.0));
    }

    private int mondayReductionPercent(LocalDate date) {
        if (date == null || date.getDayOfWeek() != DayOfWeek.MONDAY || database.isHoliday(date)) {
            return 0;
        }
        return MONDAY_REDUCTION_PERCENT;
    }

    private static int roundUp(double cost) {
        return (int) Math.ceil(cost);
    }
}
