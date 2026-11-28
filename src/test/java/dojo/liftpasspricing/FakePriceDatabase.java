package dojo.liftpasspricing;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Banco em memória para testar a regra de preço sem JDBC. */
class FakePriceDatabase implements PriceDatabase {

    private final Map<String, Integer> baseCosts = new HashMap<>();
    private final Set<LocalDate> holidays = new HashSet<>();

    FakePriceDatabase withBaseCost(String type, int cost) {
        baseCosts.put(type, cost);
        return this;
    }

    FakePriceDatabase withHoliday(String isoDate) {
        holidays.add(LocalDate.parse(isoDate));
        return this;
    }

    @Override
    public Optional<Integer> findBaseCost(String type) {
        return Optional.ofNullable(baseCosts.get(type));
    }

    @Override
    public void saveBaseCost(String type, int cost) {
        baseCosts.put(type, cost);
    }

    @Override
    public boolean isHoliday(LocalDate date) {
        return holidays.contains(date);
    }
}
