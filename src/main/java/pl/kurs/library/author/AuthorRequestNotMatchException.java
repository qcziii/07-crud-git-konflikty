package pl.kurs.library.author;

public class AuthorRequestNotMatchException extends RuntimeException {
    public AuthorRequestNotMatchException(String message) {
        super(message);
    }
}
