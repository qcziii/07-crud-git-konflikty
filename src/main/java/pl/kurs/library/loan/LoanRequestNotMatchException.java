package pl.kurs.library.loan;

public class LoanRequestNotMatchException extends RuntimeException {
    public LoanRequestNotMatchException(String message) {
        super(message);
    }
}
