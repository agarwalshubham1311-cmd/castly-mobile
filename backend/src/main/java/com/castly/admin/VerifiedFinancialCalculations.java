package com.castly.admin;

import java.math.*;
import java.time.*;
import java.util.*;

/** Pure calculation contract, not a provider adapter or proof that financial facts exist. */
public final class VerifiedFinancialCalculations {
  private VerifiedFinancialCalculations() {}
  public enum Period { MONTH, YEAR }
  public enum Provenance { VERIFIED_PROVIDER, SYNTHETIC_FIXTURE }
  public record Fact(String source, String purchaser, String currency, Instant verifiedAt,
      Provenance provenance, BigDecimal pretaxSale, BigDecimal pretaxRefund,
      BigDecimal tax, BigDecimal fee, BigDecimal settlement, BigDecimal recurringPretaxPrice,
      String recurringContract, Period period, LocalDate periodStart, LocalDate periodEnd, Boolean activePaidRecurring) {
    public Fact {
      if(source==null||source.isBlank()||source.length()>100||purchaser==null||purchaser.isBlank()||purchaser.length()>100||verifiedAt==null||provenance==null)
        throw new IllegalArgumentException("Verified source, account and provenance are required");
      Currency unit;
      try{unit=Currency.getInstance(currency);}catch(Exception error){throw new IllegalArgumentException("ISO currency required");}
      if(unit.getDefaultFractionDigits()<0)throw new IllegalArgumentException("Concrete currency required");
      for(BigDecimal amount:new BigDecimal[]{pretaxSale,pretaxRefund,tax,fee,settlement,recurringPretaxPrice})
        if(amount!=null&&(amount.precision()>24||amount.scale()>unit.getDefaultFractionDigits()))throw new IllegalArgumentException("Exact non-negative currency amount required");
      for(BigDecimal amount:new BigDecimal[]{pretaxSale,pretaxRefund,tax,fee,recurringPretaxPrice})if(amount!=null&&amount.signum()<0)throw new IllegalArgumentException("Non-negative sale, refund, tax, fee and recurring amounts required");
      if(period!=null&&(periodStart==null||periodEnd==null||!periodEnd.equals(period==Period.MONTH?periodStart.plusMonths(1):periodStart.plusYears(1))))throw new IllegalArgumentException("Verified calendar billing period required");
      if(Boolean.TRUE.equals(activePaidRecurring)&&(recurringContract==null||recurringContract.isBlank()||recurringContract.length()>100||period==null||periodStart==null||periodEnd==null))throw new IllegalArgumentException("Active recurring access requires its verified billing interval");
    }
  }
  public record Metric(String status,BigDecimal value,String reason,String definition) {}
  public record Report(String currency,Provenance provenance,LocalDate asOf,Map<String,Metric> metrics,String rounding) {}
  private static Metric unavailable(String reason,String definition){return new Metric("UNAVAILABLE",null,reason,definition);}
  private static Metric available(BigDecimal amount,int scale,String definition){return new Metric("AVAILABLE",amount.setScale(scale,RoundingMode.HALF_EVEN),null,definition);}
  private static Metric sum(List<Fact> facts,java.util.function.Function<Fact,BigDecimal> field,int scale,String definition){
    if(facts.isEmpty()||facts.stream().anyMatch(f->field.apply(f)==null))return unavailable("Required verified source amount is absent; unknown is not zero",definition);
    return available(facts.stream().map(field).reduce(BigDecimal.ZERO,BigDecimal::add),scale,definition);
  }
  public static List<Report> calculate(List<Fact> facts,LocalDate asOf,Provenance scope){
    Objects.requireNonNull(asOf);Objects.requireNonNull(scope);
    if(facts==null||facts.size()>10000)throw new IllegalArgumentException("Bounded financial fact set required");
    var sources=new HashSet<String>();var groups=new TreeMap<String,List<Fact>>();
    for(Fact f:facts){if(f.provenance()!=scope||!f.verifiedAt().isBefore(asOf.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant())||!sources.add(f.source()))throw new IllegalArgumentException("Mixed provenance, future verification or duplicate source");groups.computeIfAbsent(f.currency(),k->new ArrayList<>()).add(f);}
    var reports=new ArrayList<Report>();
    for(var entry:groups.entrySet()){
      String currency=entry.getKey();int scale=Currency.getInstance(currency).getDefaultFractionDigits();var rows=entry.getValue();var metrics=new LinkedHashMap<String,Metric>();
      var gross=sum(rows,Fact::pretaxSale,scale,"Sum of verified pretax transaction sales in the supplied report cohort, before refunds; excludes booking value and entitlements");
      var refunds=sum(rows,Fact::pretaxRefund,scale,"Sum of verified pretax refunds attributable to the supplied report cohort");
      metrics.put("gross_verified_sales",gross);metrics.put("verified_refunds",refunds);
      metrics.put("net_sales",gross.value()==null||refunds.value()==null?unavailable("Verified sale or refund amounts missing","Gross verified pretax sales minus verified pretax refunds; fees and settlement are separate"):available(gross.value().subtract(refunds.value()),scale,"Gross verified pretax sales minus verified pretax refunds; fees and settlement are separate"));
      metrics.put("verified_taxes",sum(rows,Fact::tax,scale,"Verified tax component; excluded from pretax sales and recurring revenue"));
      metrics.put("fees",sum(rows,Fact::fee,scale,"Verified provider fees, never an assumed commission"));metrics.put("settlement",sum(rows,Fact::settlement,scale,"Verified settled amounts; never inferred from sales minus fees"));
      var active=rows.stream().filter(f->Boolean.TRUE.equals(f.activePaidRecurring())&&!asOf.isBefore(f.periodStart())&&asOf.isBefore(f.periodEnd())).toList();
      if(active.stream().map(Fact::recurringContract).distinct().count()!=active.size())throw new IllegalArgumentException("Duplicate active recurring contract");
      String mrrDefinition="As-of active verified recurring pretax contract prices, monthly price or annual price / 12; no entitlement-derived or booking revenue";
      boolean unknown=rows.stream().anyMatch(f->f.activePaidRecurring()==null)||active.stream().anyMatch(f->f.recurringPretaxPrice()==null);
      BigDecimal preciseMrr=active.stream().filter(f->f.recurringPretaxPrice()!=null).map(f->f.period()==Period.YEAR?f.recurringPretaxPrice().divide(BigDecimal.valueOf(12),12,RoundingMode.HALF_EVEN):f.recurringPretaxPrice()).reduce(BigDecimal.ZERO,BigDecimal::add);
      Metric mrr=unknown?unavailable("Verified recurring lifecycle or amount missing",mrrDefinition):available(preciseMrr,scale,mrrDefinition);
      metrics.put("mrr",mrr);metrics.put("arr",mrr.value()==null?unavailable("MRR unavailable","Annualized normalized recurring revenue = MRR x 12, not recognized annual sales"):available(preciseMrr.multiply(BigDecimal.valueOf(12)),scale,"Annualized normalized recurring revenue = MRR x 12, not recognized annual sales"));
      long accounts=active.stream().map(Fact::purchaser).distinct().count();
      metrics.put("arppu",mrr.value()==null||accounts==0?unavailable("No reliable positive verified recurring payer denominator","Monthly recurring ARPPU = MRR / distinct active verified recurring payer accounts"):available(preciseMrr.divide(BigDecimal.valueOf(accounts),12,RoundingMode.HALF_EVEN),scale,"Monthly recurring ARPPU = MRR / distinct active verified recurring payer accounts"));
      reports.add(new Report(currency,scope,asOf,Collections.unmodifiableMap(metrics),"HALF_EVEN at currency precision, recurring annual normalization uses 12 decimal places; currencies never combined"));
    }
    return List.copyOf(reports);
  }
  public static Map<String,String> availabilityContract(){return Map.of("actual_financial_data","UNAVAILABLE: verified amount, currency, lifecycle, refund, tax, fee and settlement adapters are not installed", "synthetic_calculations","Calculation tests only; synthetic fixtures are never actual revenue", "sources_excluded","Booking budgets, entitlement counts, promotional and complimentary access", "currency","Separate ISO currency reports; no inferred exchange rates", "financial_retention","Statutory financial retention is unspecified; no financial erasure rule is inferred");}
}
