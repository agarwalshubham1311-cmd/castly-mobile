package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
class MarketplaceSupplyTest {
 @Test void demandIntensityIsAnExactRatioNotPercentageOrAvailability(){
  assertEquals(new BigDecimal("5.0000"),MarketplaceSupply.intensity(30,6));
  assertEquals(new BigDecimal("0.3333"),MarketplaceSupply.intensity(1,3));
  assertEquals(new BigDecimal("0.0000"),MarketplaceSupply.intensity(0,6));
 }
 @Test void zeroAndInvalidDenominatorsAreNeverFabricatedAsZero(){
  assertThrows(IllegalArgumentException.class,()->MarketplaceSupply.intensity(10,0));
  assertThrows(IllegalArgumentException.class,()->MarketplaceSupply.intensity(-1,5));
 }
}
