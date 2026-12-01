package org.stupormundi.chunk;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** The contents of {@code chunks.json}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChunksFile {
    public String bookId;
    public List<Chunk> chunks;
}
