import java.util.UUID;

// ============================================================================
// 1. DOMAIN MODELS
// ============================================================================
class PaymentRequest {
    private final String transactionId;
    private final String sender;
    private final double amount;
    private final String currency;

    public PaymentRequest(String sender, double amount, String currency) {
        this.transactionId = UUID.randomUUID().toString(); // System auto-generates tracking ID
        this.sender = sender;
        this.amount = amount;
        this.currency = currency;
    }

    public String getTransactionId() { return transactionId; }
    public String getSender() { return sender; }
    public double getAmount() { return amount; }
    public String getCurrency() { return currency; }
}

// ============================================================================
// 2. THE UNIFIED COMPONENT INTERFACE
// ============================================================================
// Both our core gateways and our proxy wrapper implement this common interface
interface PaymentProcessor {
    boolean processPayment(PaymentRequest request);
}

// ============================================================================
// 3. THE TEMPLATE METHOD PATTERN (CORE FLOW LAYER)
// ============================================================================
abstract class PaymentGateway implements PaymentProcessor {

    // Final template method defining the exact order of internal operations
    @Override
    public final boolean processPayment(PaymentRequest request) {
        System.out.println("\n[Gateway Engine] Beginning processing pipeline for Txn: " + request.getTransactionId());
        
        if (!validatePayment(request)) {
            System.out.println("[Gateway Engine] Stop: Validation stage failed.");
            return false;
        }
        
        if (!initiatePayment(request)) {
            System.out.println("[Gateway Engine] Stop: Banking network rejected execution.");
            return false;
        }
        
        return confirmPayment(request);
    }

    // Protected hooks for concrete providers to override
    protected abstract boolean validatePayment(PaymentRequest request);
    protected abstract boolean initiatePayment(PaymentRequest request);
    protected abstract boolean confirmPayment(PaymentRequest request);
}

// Concrete Provider A: Paytm
class PaytmGateway extends PaymentGateway {
    private int mockFailureCounter = 0; // Internal tracker to demonstrate retry behavior

    @Override
    protected boolean validatePayment(PaymentRequest request) {
        System.out.println("  ↳ [Paytm] Checking parameters... Must be INR currency.");
        return "INR".equals(request.getCurrency()) && request.getAmount() > 0;
    }

    @Override
    protected boolean initiatePayment(PaymentRequest request) {
        mockFailureCounter++;
        System.out.print("  ↳ [Paytm] Sending core banking payload... ");
        
        // Simulates 2 failed drops before letting the third attempt go through successfully
        if (mockFailureCounter < 3) {
            System.out.println("❌ Drop! Network Timeout.");
            return false;
        }
        System.out.println("✅ Settled with success!");
        return true;
    }

    @Override
    protected boolean confirmPayment(PaymentRequest request) {
        System.out.println("  ↳ [Paytm] Generation of internal ledger complete.");
        return true;
    }
}

// Concrete Provider B: Razorpay
class RazorpayGateway extends PaymentGateway {
    @Override
    protected boolean validatePayment(PaymentRequest request) {
        System.out.println("  ↳ [Razorpay] Validating multi-currency configuration keys.");
        return request.getAmount() > 0;
    }

    @Override
    protected boolean initiatePayment(PaymentRequest request) {
        System.out.println("  ↳ [Razorpay] Forwarding route request directly downstream to global bank APIs: ✅ Approved.");
        return true;
    }

    @Override
    protected boolean confirmPayment(PaymentRequest request) {
        System.out.println("  ↳ [Razorpay] Webhook confirmation broadcasted.");
        return true;
    }
}

// ============================================================================
// 4. THE STRATEGY PATTERN (RETRY ALGORITHMS LAYER)
// ============================================================================
interface RetryStrategy {
    boolean execute(java.util.function.BooleanSupplier action);
}

class LinearRetry implements RetryStrategy {
    private final int maxRetries;
    private final long delayMs;

    public LinearRetry(int maxRetries, long delayMs) {
        this.maxRetries = maxRetries;
        this.delayMs = delayMs;
    }

    @Override
    public boolean execute(java.util.function.BooleanSupplier action) {
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            if (attempt > 1) {
                System.out.println("[Retry Engine] Applying Linear Wait: Attempt #" + attempt + " coming up in " + delayMs + "ms...");
                try { Thread.sleep(delayMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
            if (action.getAsBoolean()) {
                return true; // Broke out early because execution succeeded!
            }
        }
        return false;
    }
}

class ExponentialBackoffRetry implements RetryStrategy {
    private final int maxRetries;
    private final long baseDelayMs;

    public ExponentialBackoffRetry(int maxRetries, long baseDelayMs) {
        this.maxRetries = maxRetries;
        this.baseDelayMs = baseDelayMs;
    }

    @Override
    public boolean execute(java.util.function.BooleanSupplier action) {
        long currentDelay = baseDelayMs;
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            if (attempt > 1) {
                System.out.println("[Retry Engine] Applying Exponential Back-off: Attempt #" + attempt + " coming up in " + currentDelay + "ms...");
                try { Thread.sleep(currentDelay); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                currentDelay *= 2; // Progressive compounding multiplier sequence
            }
            if (action.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }
}

// ============================================================================
// 5. THE PROXY PATTERN (MIDDLEMAN STRUCTURAL WRAPPER)
// ============================================================================
class ResilientGatewayProxy implements PaymentProcessor {
    private final PaymentProcessor realGateway;
    private final RetryStrategy retryStrategy;

    public ResilientGatewayProxy(PaymentProcessor realGateway, RetryStrategy retryStrategy) {
        this.realGateway = realGateway;
        this.retryStrategy = retryStrategy;
    }

    @Override
    public boolean processPayment(PaymentRequest request) {
        System.out.println("[Proxy Wrapper] Activating proxy interceptor guard policies.");
        // We pass the execution action forward without altering anything about the original classes
        return retryStrategy.execute(() -> realGateway.processPayment(request));
    }
}

// ============================================================================
// 6. CLIENT RUNTIME SIMULATION ENVIRONMENT
// ============================================================================
public class PaymentGatewayApplication {
    public static void main(String[] args) {
        System.out.println("=== BOOTSTRAPPING HIGHLY RESILIENT ARCHITECTURE ENVIRONMENT ===");

        // Setup Paytm with a Linear Retry strategy (3 max attempts, 150ms pauses)
        PaymentProcessor paytmProxy = new ResilientGatewayProxy(
            new PaytmGateway(), 
            new LinearRetry(3, 150)
        );

        // Setup Razorpay with an Exponential Back-off strategy (3 max attempts, 100ms base wait)
        PaymentProcessor razorpayProxy = new ResilientGatewayProxy(
            new RazorpayGateway(), 
            new ExponentialBackoffRetry(3, 100)
        );

        // Scenario 1: Execute payment via Paytm (This will drop twice then pass on attempt 3)
        PaymentRequest clientReq1 = new PaymentRequest("Aditya", 2500.00, "INR");
        System.out.println("\n--------------------------------------------------------------");
        System.out.println("Scenario A: Processing transaction through the Paytm Network...");
        System.out.println("--------------------------------------------------------------");
        boolean result1 = paytmProxy.processPayment(clientReq1);
        System.out.println("\n>>> Final Client Response Notice: " + (result1 ? "SUCCESS" : "FAILURE") + " <<<");

        // Scenario 2: Execute standard clean payment via Razorpay
        PaymentRequest clientReq2 = new PaymentRequest("Shubham", 75.50, "USD");
        System.out.println("\n--------------------------------------------------------------");
        System.out.println("Scenario B: Processing transaction through the Razorpay Network...");
        System.out.println("--------------------------------------------------------------");
        boolean result2 = razorpayProxy.processPayment(clientReq2);
        System.out.println("\n>>> Final Client Response Notice: " + (result2 ? "SUCCESS" : "FAILURE") + " <<<");
    }
}