package com.yubi.bondpricing.api;

import com.yubi.bondpricing.domain.BondPricingException;
import com.yubi.bondpricing.domain.InvalidTermSheetException;
import com.yubi.bondpricing.domain.MarketDataException;
import com.yubi.bondpricing.domain.YieldConvergenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps domain and validation exceptions into structured RFC-7807 ProblemDetail HTTP responses.
 */
@RestControllerAdvice
public class RestExceptionHandler {

    @ExceptionHandler({InvalidTermSheetException.class, MarketDataException.class, IllegalArgumentException.class})
    public ProblemDetail handleBadRequest(RuntimeException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Invalid Bond Pricing Input");
        return pd;
    }

    @ExceptionHandler(YieldConvergenceException.class)
    public ProblemDetail handleConvergenceFailure(YieldConvergenceException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        pd.setTitle("Yield Root-Finding Failure");
        return pd;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Request Validation Failed");
        return pd;
    }

    @ExceptionHandler(BondPricingException.class)
    public ProblemDetail handleGenericDomain(BondPricingException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage());
        pd.setTitle("Bond Pricing Engine Error");
        return pd;
    }
}
