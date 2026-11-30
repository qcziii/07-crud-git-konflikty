package pl.kurs.library.book;

public class BookRequestNotMatchException extends RuntimeException{
    public BookRequestNotMatchException(String message) {
            super(message);
        }
}
