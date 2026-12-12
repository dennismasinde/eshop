package io.maddennis.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DeliveryFeeService {

    private final long nairobiFee;
    private final long countrywideFee;

    public DeliveryFeeService(@Value("${shop.delivery.nairobi-fee:300}") long nairobiFee,
                              @Value("${shop.delivery.countrywide-fee:600}") long countrywideFee) {
        this.nairobiFee = nairobiFee;
        this.countrywideFee = countrywideFee;
    }

    public long feeFor(String county) {
        return "Nairobi".equalsIgnoreCase(county == null ? "" : county.trim()) ? nairobiFee : countrywideFee;
    }
}
