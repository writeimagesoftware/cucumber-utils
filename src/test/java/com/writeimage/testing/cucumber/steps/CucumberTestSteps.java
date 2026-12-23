package com.writeimage.testing.cucumber.steps;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.writeimage.testing.cucumber.TestData;
import com.writeimage.testing.cucumber.glue.ScenarioContext;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assertions;

public class CucumberTestSteps {
  // ---------------------------------------------------------------- model

  public static class Product {
    final String name;
    final BigDecimal price;
    int stock;

    @JsonCreator
    public Product(@JsonProperty("name") String name, @JsonProperty("price") BigDecimal price) {
      this.name = name;
      this.price = price;
      this.stock = 10;
    }
  }

  private TestData<Product> catalog = new TestData<>("/data/catalog.json", Product.class);

  private static final BigDecimal FREE_SHIPPING_THRESHOLD = money(75.00);
  private static final BigDecimal STANDARD_SHIPPING = money(4.99);
  private static final BigDecimal EXPRESS_SHIPPING = money(12.99);

  // ---------------------------------------------------------------- state
  private ScenarioContext scenarioContext = new ScenarioContext();

  private static final String SHOP_OPEN = "shopOpen";
  private static final String SIGNED_IN_CUSTOMER = "signedInCustomer";

  private final Map<String, Long> cart = new LinkedHashMap<>();
  private static final String FORCED_TOTAL =
      "forcedTotal"; // used when a scenario only states a total

  private static final String SHIPPING_METHOD = "shippingMethod";

  private static final String SHIPPING_COST = "shippingCost";
  private static final String ORDER_TOTAL = "orderTotal";
  private static final String DISCOUNT_AMOUNT = "discountAmount";

  private static final String LAST_MESSAGE = "lastMessage";
  private static final String PAYMENT_AUTHORIZED = "paymentAuthorized";

  private int responseStatus;
  private String responseBody;

  private String emailTemplate;
  private String emailBody;

  private static final String GIFT_MESSAGE = "giftMessage";

  @Before
  public void init() {
    scenarioContext.set(SHIPPING_METHOD, "standard");
  }

  // -------------------------------------------------------------- helpers

  private static BigDecimal money(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
  }

  private static BigDecimal money(String value) {
    return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP);
  }

  /** Looks up a product, creating a default one if the scenario never defined it. */
  private Product ensureProduct(String name) {
    if ("Exception".equals(name)) {
      throw new RuntimeException("invalid name '%s'".formatted(name));
    }
    return catalog.get(name);
  }

  private void tryAdd(final String name, int quantity) {
    scenarioContext.executeWhen(
        () -> {
          Product product = ensureProduct(name);
          scenarioContext.setInputObject(product);
        },
        () -> {
          Product product = scenarioContext.getInputObject(Product.class);
          if (product.stock < quantity) {
            scenarioContext.set(LAST_MESSAGE, "Sorry, this item is out of stock");
            return;
          }
          product.stock -= quantity;
          cart.merge(name, Long.valueOf(quantity), Long::sum);
        },
        () -> {
          Product product = scenarioContext.getInputObject(Product.class);
          if ("Exception".equals(name)) {
            Assertions.assertNull(product);
          } else {
            Assertions.assertEquals(name, product.name);
          }
        });
  }

  private BigDecimal cartTotal() {
    BigDecimal total = BigDecimal.ZERO;
    for (Map.Entry<String, Long> line : cart.entrySet()) {
      total =
          total.add(
              ensureProduct(line.getKey())
                  .price
                  .multiply(BigDecimal.valueOf(line.getValue().longValue())));
    }
    return total.setScale(2, RoundingMode.HALF_UP);
  }

  private BigDecimal currentTotal() {
    BigDecimal forcedTotal = scenarioContext.get(FORCED_TOTAL, BigDecimal.class);
    return forcedTotal != null ? forcedTotal : cartTotal();
  }

  private long itemCount() {
    return cart.values().stream().mapToLong(Long::longValue).sum();
  }

  private String authorize() {
    scenarioContext.set(PAYMENT_AUTHORIZED, Boolean.TRUE);
    return "confirmed";
  }

  private String cardDeclined() {
    scenarioContext.set(PAYMENT_AUTHORIZED, Boolean.FALSE);
    return "pending payment";
  }

  // ================================================== Background steps

  @Given("the shop is open for business")
  public void theShopIsOpenForBusiness() {
    scenarioContext.set(SHOP_OPEN, Boolean.TRUE);
  }

  @Given("a registered customer {string} is signed in")
  public void aRegisteredCustomerIsSignedIn(String email) {
    scenarioContext.set(SIGNED_IN_CUSTOMER, email);
  }

  @Given("the customer's cart is empty")
  public void theCustomersCartIsEmpty() {
    cart.clear();
    scenarioContext.set(FORCED_TOTAL, null);
  }

  // ===================================================== Catalog steps

  @Given("the catalog contains a product {string} priced at {bigdecimal}")
  public void theCatalogContainsAProductPricedAt(String name, BigDecimal price) {
    Product product = catalog.get(name);
    Assertions.assertNotNull(product);
    Assertions.assertEquals(name, product.name);
    Assertions.assertEquals(price, product.price);
  }

  @Given("the catalog contains a product {string} with stock {int}")
  public void theCatalogContainsAProductWithStock(String name, int stock) {
    Product product = catalog.get(name);
    Assertions.assertNotNull(product);
    Assertions.assertEquals(name, product.name);
    product.stock = stock;
  }

  @Given("the catalog contains the following products:")
  public void theCatalogContainsTheFollowingProducts(DataTable table) {
    for (Map<String, String> row : table.asMaps()) {
      String name = row.get("name");
      Product product = catalog.get(name);
      Assertions.assertNotNull(product);
      Assertions.assertEquals(name, product.name);
      product.stock = Integer.parseInt(row.get("stock"));
    }
  }

  // ======================================================== Cart steps

  @Given("the cart contains {string}")
  public void theCartContains(String name) {
    tryAdd(name, 1);
  }

  @Given("get the result of a cart")
  public void getTheResultOfACart() {
    tryAdd("Wall Charger", 1);
    IllegalStateException ex =
        Assertions.assertThrows(
            IllegalStateException.class, () -> scenarioContext.getResult(String.class));
    Assertions.assertEquals(
        "the invoked method returns void, so there is no result", ex.getMessage());
  }

  @Given("get the result of an exception cart")
  public void getTheResultOfAnExceptionCart() {
    IllegalStateException ex =
        Assertions.assertThrows(
            IllegalStateException.class, () -> scenarioContext.getResult(String.class));
    Assertions.assertEquals("the invoked method threw an exception", ex.getMessage());
  }

  @Given("the customer's cart contains {string}")
  public void theCustomersCartContains(String name) {
    tryAdd(name, 1);
  }

  @Given("the cart contains the following items:")
  public void theCartContainsTheFollowingItems(DataTable table) {
    for (Map<String, String> row : table.asMaps()) {
      tryAdd(row.get("name"), Integer.parseInt(row.get("quantity")));
    }
  }

  @When("the customer adds {string} to the cart")
  public void theCustomerAddsToTheCart(String name) {
    tryAdd(name, 1);
  }

  @When("the customer tries to add {string} to the cart")
  public void theCustomerTriesToAddToTheCart(String name) {
    tryAdd(name, 1);
  }

  @When("the customer adds all catalog products to the cart")
  public void theCustomerAddsAllCatalogProductsToTheCart() {
    for (String name : catalog.keys()) {
      tryAdd(name, 1);
    }
  }

  @When("the customer adds these items to the cart:")
  public void theCustomerAddsTheseItemsToTheCart(DataTable table) {
    for (Map<String, String> row : table.asMaps()) {
      tryAdd(row.get("name"), Integer.parseInt(row.get("quantity")));
    }
  }

  @When("the customer removes {string} from the cart")
  public void theCustomerRemovesFromTheCart(String name) {
    Long removed = cart.remove(name);
    if (removed != null) {
      ensureProduct(name).stock += removed.longValue();
    }
  }

  @Then("the cart contains {int} item(s)")
  public void theCartContainsItems(int expected) {
    Assertions.assertEquals(expected, itemCount());
  }

  @Then("the cart is empty")
  public void theCartIsEmpty() {
    Assertions.assertTrue(cart.isEmpty(), "Expected an empty cart but found: " + cart);
  }

  @Then("the cart is preserved")
  public void theCartIsPreserved() {
    Assertions.assertFalse(cart.isEmpty(), "Expected the cart to be preserved");
  }

  /**
   * Used as both a precondition (Given the cart total is 100.00, with an empty cart) and an
   * assertion (Then the cart total is 89.99, with items in the cart). Cucumber matches on text
   * only, not on Given/When/Then, so one definition has to serve both roles.
   */
  @Given("the cart total is {bigdecimal}")
  public void theCartTotalIs(BigDecimal expected) {
    if (cart.isEmpty() && scenarioContext.get(FORCED_TOTAL, BigDecimal.class) == null) {
      scenarioContext.set(FORCED_TOTAL, expected); // precondition
    } else {
      Assertions.assertEquals(expected, currentTotal(), "Cart total mismatch"); // assertion
    }
  }

  @Then("the cart does not offer free shipping")
  public void theCartDoesNotOfferFreeShipping() {
    Assertions.assertTrue(currentTotal().compareTo(FREE_SHIPPING_THRESHOLD) < 0);
  }

  @Then("the cart summary shows:")
  public void theCartSummaryShows(DataTable table) {
    for (Map<String, String> row : table.asMaps()) {
      String name = row.get("name");
      int quantity = Integer.parseInt(row.get("quantity"));
      BigDecimal lineTotal = money(row.get("line total"));

      Assertions.assertEquals(
          quantity, cart.getOrDefault(name, Long.valueOf(0)), "Quantity of " + name);
      BigDecimal actual =
          ensureProduct(name)
              .price
              .multiply(BigDecimal.valueOf(quantity))
              .setScale(2, RoundingMode.HALF_UP);
      Assertions.assertEquals(0, lineTotal.compareTo(actual), "Line total of " + name);
    }
  }

  // ================================================= Messages / stock

  @Then("the customer sees the message {string}")
  public void theCustomerSeesTheMessage(String expected) {
    Assertions.assertEquals(expected, scenarioContext.get(LAST_MESSAGE, String.class));
  }

  @Then("the product {string} shows stock {int}")
  public void theProductShowsStock(String name, int expected) {
    Assertions.assertEquals(expected, ensureProduct(name).stock);
  }

  // =================================================== API / doc strings

  @When("the client POSTs to {string} with the body:")
  public void theClientPostsToWithTheBody(String path, String body) {
    boolean valid = "/api/orders".equals(path) && !cart.isEmpty() && body.contains("\"items\"");
    responseStatus = valid ? 201 : 400;
    responseBody = valid ? "Order created successfully" : "Bad request";
  }

  @Then("the response status is {int}")
  public void theResponseStatusIs(int expected) {
    Assertions.assertEquals(expected, responseStatus);
  }

  @Then("the response body is:")
  public void theResponseBodyIs(String expected) {
    Assertions.assertEquals(expected.trim(), responseBody);
  }

  // ===================================================== Email template

  @Given("a confirmation email template:")
  public void aConfirmationEmailTemplate(String template) {
    emailTemplate = template;
  }

  @When("the order {string} is confirmed for {string}")
  public void theOrderIsConfirmedFor(String orderId, String name) {
    emailBody = emailTemplate.replace("{{name}}", name).replace("{{order_id}}", orderId);
  }

  @Then("the email body contains {string}")
  public void theEmailBodyContains(String expected) {
    Assertions.assertTrue(emailBody.contains(expected), "Email body was:\n" + emailBody);
  }

  // ============================================= Shipping (Outline rows)

  @Given("the customer selects {string} shipping")
  public void theCustomerSelectsShipping(String method) {
    scenarioContext.set(SHIPPING_METHOD, method);
  }

  @When("the customer proceeds to checkout")
  public void theCustomerProceedsToCheckout() {
    BigDecimal total = currentTotal();
    if ("express".equals(scenarioContext.get(SHIPPING_METHOD, String.class))) {
      scenarioContext.set(SHIPPING_COST, EXPRESS_SHIPPING);
    } else {
      scenarioContext.set(
          SHIPPING_COST,
          total.compareTo(FREE_SHIPPING_THRESHOLD) >= 0 ? money(0.00) : STANDARD_SHIPPING);
    }
    scenarioContext.set(
        ORDER_TOTAL, total.add(scenarioContext.get(SHIPPING_COST, BigDecimal.class)));
  }

  @Then("the shipping cost is {bigdecimal}")
  public void theShippingCostIs(BigDecimal expected) {
    BigDecimal shippingCost = scenarioContext.get(SHIPPING_COST, BigDecimal.class);
    Assertions.assertEquals(
        0, expected.compareTo(shippingCost), "Shipping cost was " + shippingCost);
  }

  @Then("the order total is {bigdecimal}")
  public void theOrderTotalIs(BigDecimal expected) {
    BigDecimal orderTotal = scenarioContext.get(ORDER_TOTAL, BigDecimal.class);
    Assertions.assertEquals(0, expected.compareTo(orderTotal), "Order total was " + orderTotal);
  }

  // ============================================================ Discounts

  @When("the customer applies the discount code {string}")
  public void theCustomerAppliesTheDiscountCode(String code) {
    BigDecimal rate =
        switch (code) {
          case "SAVE10" -> new BigDecimal("0.10");
          case "HALFOFF" -> new BigDecimal("0.50");
          default -> BigDecimal.ZERO;
        };
    scenarioContext.set(
        DISCOUNT_AMOUNT, currentTotal().multiply(rate).setScale(2, RoundingMode.HALF_UP));
  }

  @Then("the discount amount is {bigdecimal}")
  public void theDiscountAmountIs(BigDecimal expected) {
    BigDecimal discountAmount = scenarioContext.get(DISCOUNT_AMOUNT, BigDecimal.class);
    Assertions.assertEquals(
        0, expected.compareTo(discountAmount), "Discount was " + discountAmount);
  }

  // ========================================================= Gift message

  @When("the customer adds a gift message:")
  public void theCustomerAddsAGiftMessage(String message) {
    scenarioContext.set(GIFT_MESSAGE, message.trim());
  }

  @Then("the packing slip shows the recipient {string}")
  public void thePackingSlipShowsTheRecipient(String recipient) {
    String giftMessage = scenarioContext.get(GIFT_MESSAGE, String.class);
    Matcher matcher = Pattern.compile("^Dear (.+?),").matcher(giftMessage);
    Assertions.assertTrue(matcher.find(), "No recipient found in: " + giftMessage);
    Assertions.assertEquals(recipient, matcher.group(1));
  }

  // ================================================== Rule: payments

  @Given("the customer has entered shipping details")
  public void theCustomerHasEnteredShippingDetails() {
    // Nothing to model for this demo; shipping details are assumed valid.
  }

  @When("the customer pays with a valid card")
  public void theCustomerPaysWithAValidCard() {
    scenarioContext.executeWhen(this::authorize);
  }

  @When("the customer pays with a card that is declined")
  public void theCustomerPaysWithACardThatIsDeclined() {
    scenarioContext.executeWhen(this::cardDeclined);
  }

  @When("the customer pays with card number {string} expiring {string}")
  public void theCustomerPaysWithCardNumberExpiring(String number, String expiry) {
    scenarioContext.executeWhen(
        () -> {
          String[] parts = expiry.split("/");
          YearMonth expires =
              YearMonth.of(2000 + Integer.parseInt(parts[1]), Integer.parseInt(parts[0]));
          scenarioContext.setInputObject(expires);
        },
        () -> {
          YearMonth expires = scenarioContext.getInputObject(YearMonth.class);
          if (number.length() != 16) {
            throw new RuntimeException("Invalid card number");
          } else if (expires.isBefore(YearMonth.now())) {
            throw new RuntimeException("Card expired");
          } else if (number.equals("4000000000000002")) {
            throw new RuntimeException("Card declined");
          } else {
            return authorize();
          }
        },
        () -> {
          YearMonth expires = scenarioContext.getInputObject(YearMonth.class);
          if (expires != null) {
            Assertions.assertTrue(expires.getYear() >= 2000);
          }
        });
  }

  @Then("the payment is authorized")
  public void thePaymentIsAuthorized() {
    Assertions.assertTrue(scenarioContext.get(PAYMENT_AUTHORIZED, Boolean.class).booleanValue());
  }

  @Then("the payment is not authorized")
  public void thePaymentIsNotAuthorised() {
    Assertions.assertFalse(scenarioContext.get(PAYMENT_AUTHORIZED, Boolean.class).booleanValue());
  }

  @Then("the order status is {string}")
  public void theOrderStatusIs(String expected) {
    Assertions.assertTrue(scenarioContext.hasResult(), "has result");
    Assertions.assertEquals(expected, scenarioContext.getResult(String.class));
  }

  @Then("the customer sees the error {string}")
  public void theCustomerSeesTheError(String expected) {
    Assertions.assertTrue(scenarioContext.threwException(), "threw exception");
    Assertions.assertEquals(expected, scenarioContext.getException().getMessage());
  }

  @When("authorized is called {int} times with {int} threads")
  public void performanceTest(int executions, int threads) throws Exception {
    scenarioContext.executePerformanceTest(executions, threads, 5000, null, this::authorize, null);
  }

  @When("authorized failed is called {int} times with {int} threads")
  public void performanceTestFailed(int executions, int threads) throws Exception {
    scenarioContext.executePerformanceTest(
        executions,
        threads,
        5000,
        null,
        () -> {
          throw new RuntimeException("failure");
        },
        null);
  }

  @When(
      "authorized interrupted is called {int} times with {int} threads it returns in less than {int} milliseconds {int} pecent of the time")
  public void performanceTestInterrupted(int executions, int threads, int time, int percent)
      throws Exception {
    Thread currentThread = Thread.currentThread();
    Assertions.assertThrows(
        CancellationException.class,
        () ->
            scenarioContext.executePerformanceTest(
                executions,
                threads,
                50000,
                time,
                percent,
                null,
                () -> {
                  currentThread.interrupt();
                },
                null));
  }

  @When(
      "authorized exception is called {int} times with {int} threads it returns in less than {int} milliseconds {int} pecent of the time")
  public void performanceTestException(int executions, int threads, int time, int percent) {
    AssertionError ex =
        Assertions.assertThrows(
            AssertionError.class,
            () ->
                scenarioContext.executePerformanceTest(
                    executions,
                    threads,
                    50000,
                    time,
                    percent,
                    null,
                    () -> {
                      throw new RuntimeException("failure");
                    },
                    null));
    Assertions.assertEquals("20 performance tests failed", ex.getMessage());
  }

  @Then("it returns in less than {int} milliseconds {int} pecent of the time")
  public void assertPerformanceTest(int time, int percent) throws Exception {
    scenarioContext.assertPerformanceTestResults(time, percent);
  }

  @Then("it fails in less than {int} milliseconds {int} pecent of the time")
  public void assertPerformanceTestFailure(int time, int percent) throws Exception {
    AssertionError ex =
        Assertions.assertThrows(
            AssertionError.class,
            () -> scenarioContext.assertPerformanceTestResults(time, percent));
    Assertions.assertEquals("20 performance tests failed", ex.getMessage());
  }

  @When(
      "authorized is called {int} times with {int} threads it returns in less than {int} milliseconds {int} pecent of the time")
  public void fullPerformanceTest(int executions, int threads, int time, int percent) {
    scenarioContext.executePerformanceTest(
        executions,
        threads,
        5000,
        time,
        percent,
        () -> {
          scenarioContext.setInputObject(Long.valueOf(42));
          Assertions.assertTrue(executions > 10);
        },
        this::authorize,
        () -> {
          Assertions.assertEquals(Long.valueOf(42), scenarioContext.getInputObject(Long.class));
          Assertions.assertTrue(executions > 10);
        });
  }

  private void aVoidMethod() {
    // this is empty because we just need a void method to test
  }

  @When("the customer sets a reserved value")
  public void theCustomerSetsAReservedValue() {
    scenarioContext.executeWhen(() -> aVoidMethod());
    Assertions.assertThrows(
        IllegalArgumentException.class,
        () -> scenarioContext.set("__INPUT_OBJECT__", "This is invalid"));
  }
}
