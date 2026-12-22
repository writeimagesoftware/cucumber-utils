# language: en
# ---------------------------------------------------------------------------
# A Gherkin file exercising every keyword and construct of the language:
#
#   Language header : # language: en
#   Comments        : lines starting with #
#   Tags            : @tag (on Feature, Rule, Scenario, Scenario Outline, Examples)
#   Structure       : Feature, Rule, Background, Scenario / Example,
#                     Scenario Outline / Scenario Template, Examples / Scenarios
#   Steps           : Given, When, Then, And, But, * (asterisk)
#   Arguments       : Data Tables (|), Doc Strings (""" and ```), parameters <x>
#   Descriptions    : free-form text under Feature, Rule, Background, Scenario...
# ---------------------------------------------------------------------------

@shop @smoke @owner-qa-team
Feature: Online shop checkout
  Free-form description text goes here, directly under the Feature line.
  It can span several lines and may contain any text, as long as no line
  starts with a Gherkin keyword.

  As a customer
  I want to buy items from the online shop
  So that I can have them delivered to my home

  # Background runs before EVERY scenario in the feature (not inside Rules).
  Background: Customer is signed in with an empty cart
    The background may also have a description.

    Given the shop is open for business
    And a registered customer "alice@example.com" is signed in
    And the customer's cart is empty

  # -------------------------------------------------------------------------
  # Plain Scenario using Given / When / Then / And / But
  # -------------------------------------------------------------------------
  @cart
  Scenario: Add a single item to the cart
    A scenario description can explain intent or context in plain text.

    Given the catalog contains a product "Mechanical Keyboard" priced at 69.99
    When the customer adds "Mechanical Keyboard" to the cart
    Then the cart contains 1 item
    And the cart total is 69.99
    But the cart does not offer free shipping

  # -------------------------------------------------------------------------
  # "Example" is a synonym for "Scenario"
  # -------------------------------------------------------------------------
  @cart
  Example: Remove an item from the cart
    Given the cart contains "Mechanical Keyboard"
    When the customer removes "Mechanical Keyboard" from the cart
    Then the cart is empty

  # -------------------------------------------------------------------------
  # Asterisk (*) can replace any step keyword; handy for bullet-style lists
  # -------------------------------------------------------------------------
  @cart @asterisk
  Scenario: Checklist-style preconditions using asterisk steps
    * the catalog contains a product "USB Cable" priced at 5.00
    * the catalog contains a product "Wall Charger" priced at 15.00
    * the catalog contains a product "Monitor Stand" priced at 50.00
    * the catalog contains a product "Gaming Mouse" priced at 50.00
    * the catalog contains a product "Mechanical Keyboard" priced at 69.99   
    When the customer adds all catalog products to the cart
    * the cart contains 5 items
    * the cart total is 189.99

  # -------------------------------------------------------------------------
  # Data Table as a step argument
  # -------------------------------------------------------------------------
  @cart @datatable
  Scenario: Add several items at once using a data table
    Given the catalog contains the following products:
      | name                | price | stock |
      | Mechanical Keyboard | 69.99 | 10    |
      | Gaming Mouse        | 50.00 | 25    |
      | Monitor Stand       | 50.00 | 0     |
    When the customer adds these items to the cart:
      | name                | quantity |
      | Mechanical Keyboard | 1        |
      | Gaming Mouse        | 2        |
    Then the cart total is 169.99
    And the cart summary shows:
      | name                | quantity | line total |
      | Mechanical Keyboard | 1        | 69.99      |
      | Gaming Mouse        | 2        | 100.00     |

  # -------------------------------------------------------------------------
  # Doc String as a step argument (triple double-quotes with content type)
  # -------------------------------------------------------------------------
  @api @docstring
  Scenario: Submit an order through the API using a doc string
    Given the customer's cart contains "Gaming Mouse"
    When the client POSTs to "/api/orders" with the body:
      """json
      {
        "customer": "alice@example.com",
        "items": [
          { "sku": "MOUSE-01", "quantity": 1 }
        ],
        "shipping": {
          "method": "standard",
          "address": "1 Main Street, Edgewood, KY"
        }
      }
      """
    Then the response status is 201
    And the response body is:
      """
      Order created successfully
      """

  # -------------------------------------------------------------------------
  # Doc String using alternative backtick delimiter
  # -------------------------------------------------------------------------
  @docstring @backticks
  Scenario: Doc string delimited by backticks
    Given a confirmation email template:
      ```markdown
      Hello {{name}},

      Thank you for your order #{{order_id}}!
      ```
    When the order "1001" is confirmed for "Alice"
    Then the email body contains "Thank you for your order #1001!"

	Scenario: Performance Test
	  When authorized is called 20 times with 5 threads
	  Then it returns in less than 100 milliseconds 95 pecent of the time

	Scenario: One Step Performance Test
	  When authorized is called 20 times with 5 threads it returns in less than 100 milliseconds 95 pecent of the time
	    
  # -------------------------------------------------------------------------
  # Scenario Outline + Examples (data-driven scenario with <placeholders>)
  # -------------------------------------------------------------------------
  @shipping @outline
  Scenario Outline: Shipping cost depends on cart total and method
    Placeholders in angle brackets are replaced by values from each Examples row.

    Given the cart total is <total>
    And the customer selects "<method>" shipping
    When the customer proceeds to checkout
    Then the shipping cost is <shipping>
    And the order total is <grand_total>

    # Examples can be tagged and named; the tags apply only to those rows.
    @standard
    Examples: Standard shipping
      | total  | method   | shipping | grand_total |
      | 20.00  | standard | 4.99     | 24.99       |
      | 49.99  | standard | 4.99     | 54.98       |
      | 75.00  | standard | 0.00     | 75.00       |

    @express
    Examples: Express shipping
      | total  | method   | shipping | grand_total |
      | 20.00  | express  | 12.99    | 32.99       |
      | 75.00  | express  | 12.99    | 87.99       |

  # -------------------------------------------------------------------------
  # "Scenario Template" is a synonym for "Scenario Outline";
  # "Scenarios" is a synonym for "Examples"
  # -------------------------------------------------------------------------
  @discount @template
  Scenario Template: Apply discount codes
    Given the cart total is <total>
    When the customer applies the discount code "<code>"
    Then the discount amount is <discount>

    Scenarios: Valid and invalid codes
      | total  | code      | discount |
      | 100.00 | SAVE10    | 10.00    |
      | 100.00 | HALFOFF   | 50.00    |
      | 100.00 | EXPIRED99 | 0.00     |

  # -------------------------------------------------------------------------
  # Outline combining placeholders with a data table and doc string argument
  # -------------------------------------------------------------------------
  @outline @advanced
  Scenario Outline: Gift message is printed on the packing slip
    Given the cart contains the following items:
      | name         | quantity |
      | <item>       | 1        |
    When the customer adds a gift message:
      """
      Dear <recipient>, enjoy your <item>!
      """
    Then the packing slip shows the recipient "<recipient>"

    Examples:
      | item                | recipient |
      | Mechanical Keyboard | Bob       |
      | Gaming Mouse        | Carol     |

  # =========================================================================
  # Rules group scenarios that illustrate a single business rule.
  # Rules may have their own Background (runs after the Feature Background).
  # =========================================================================
  @rule @payment
  Rule: Payments must be authorized before an order is confirmed
    A Rule description can explain the business rule in plain language.
    Rules can contain Backgrounds, Scenarios/Examples, and Scenario Outlines.

    Background: A cart is ready for payment
      Given the customer's cart contains "Mechanical Keyboard"
      And the customer has entered shipping details

    @happy-path
    Example: Valid card is accepted
      When the customer pays with a valid card
      Then the payment is authorized
      And the order status is "confirmed"

    @sad-path
    Scenario: Declined card blocks the order
      When the customer pays with a card that is declined
      Then the payment is not authorized
      But the cart is preserved
      And the order status is "pending payment"

    Scenario Outline: Card validation errors
      When the customer pays with card number "<number>" expiring "<expiry>"
      Then the customer sees the error "<message>"

      Examples:
        | number           | expiry | message                |
        | 4000000000000002 | 12/30  | Card declined          |
        | 4000000000000069 | 01/20  | Card expired           |
        | 123              | 12/30  | Invalid card number    |

  @rule @inventory
  Rule: Out-of-stock products cannot be purchased

    Example: Attempt to buy an out-of-stock product
      Given the catalog contains a product "Monitor Stand" with stock 0
      When the customer tries to add "Monitor Stand" to the cart
      Then the customer sees the message "Sorry, this item is out of stock"
      And the cart is empty

    Example: Buying the last unit in stock
      Given the catalog contains a product "Gaming Mouse" with stock 1
      When the customer adds "Gaming Mouse" to the cart
      Then the cart contains 1 item
      And the product "Gaming Mouse" shows stock 0

	@failureTests
  Rule: Failure Tests
    @localOnly
    Example: Don't have a matching code method - Error
      Given the catalog contains a product "Gaming Mouse" with stock 1
      When the customer adds no method

		@localOnly
    Example: Step failed - Failure
      Given the catalog contains a product "Gaming Mouse" with stock 1
      When the customer adds "Gaming Mouse" to the cart
      Then the cart contains 1 item
      And the product "Gaming Mouse" shows stock 1    
      
		Example: Failed Performance Test
	  	When authorized failed is called 20 times with 5 threads
	  	Then it fails in less than 0 milliseconds 95 pecent of the time
	
		Example: Interrupted Performance Test
	  	When authorized interrupted is called 20 times with 5 threads it returns in less than 100 milliseconds 95 pecent of the time
	 
		Example: Exception Performance Test
	  	When authorized exception is called 20 times with 5 threads it returns in less than 100 milliseconds 95 pecent of the time
	  		  		        
    Example: Get result of void method
      Given the catalog contains a product "Gaming Mouse" with stock 1
      When the customer adds "Gaming Mouse" to the cart
      Then get the result of a cart
      And the product "Gaming Mouse" shows stock 0      
      
    Example: Get result of exception
      Given the catalog contains a product "Gaming Mouse" with stock 1
      When the customer adds "Exception" to the cart
      Then get the result of an exception cart
      And the product "Gaming Mouse" shows stock 1  
            
    Example: Set a reserved value
      Given the catalog contains a product "Gaming Mouse" with stock 1
      When the customer sets a reserved value
      Then get the result of a cart
      And the product "Gaming Mouse" shows stock 1        