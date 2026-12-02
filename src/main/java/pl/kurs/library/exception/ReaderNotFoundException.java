package pl.kurs.library.exception;

public class ReaderNotFoundException extends RuntimeException {
    public ReaderNotFoundException(String email) {
        super("Reader " + email + " not found");
    }
}
