package br.dev.jobson.tv.common;

/** Missing resource, or one the user may not see (both answer 404 so existence is not leaked). */
public class NotFoundException extends RuntimeException {
    public NotFoundException() {
        super("Não encontrado.");
    }
}
