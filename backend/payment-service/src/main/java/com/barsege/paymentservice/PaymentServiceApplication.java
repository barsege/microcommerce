package com.barsege.paymentservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
public class PaymentServiceApplication {

	public static void main(String[] args) {
		// The iyzico SDK uses HttpURLConnection. Never silently resend a payment POST.
		System.setProperty("sun.net.http.retryPost", "false");
		SpringApplication.run(PaymentServiceApplication.class, args);
	}

}
