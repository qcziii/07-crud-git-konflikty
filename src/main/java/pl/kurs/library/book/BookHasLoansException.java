package pl.kurs.library.book;

public class BookHasLoansException extends RuntimeException {
    public BookHasLoansException(String message) {
        super(message);
    }
}
