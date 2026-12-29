package ch.worldwidewalter.repository;

import ch.worldwidewalter.model.Prompt;
import ch.worldwidewalter.model.WalterText;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Public class to read Files of TXT type. Class implements readFile method from the ResourceReader interface.
 */
@Repository
class TextResourceReader implements ResourceReader {
    private static final Logger LOGGER = Logger.getLogger(TextResourceReader.class.getSimpleName());
    
    @Override
    public List<Prompt> readResource(Resource resource) throws ResourceReaderError.WrongResourceFormatException {
        try (var inputStreamReader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8);
             var bufferedReader = new BufferedReader(inputStreamReader)) {
            return bufferedReader.lines()
                    .filter(Objects::nonNull)
                    .filter(s -> !s.isEmpty())
                    .map(WalterText::toPrompt)
                    .filter(TextResourceReader::hasPlaceholder)
                    .toList();
        } catch (ResourceReaderError | IOException e) {
            throw new ResourceReaderError.WrongResourceFormatException();
        }
    }
    
    private static boolean hasPlaceholder(Prompt prompt) {
        if (prompt.getWalters().isEmpty()) {
            LOGGER.log(Level.WARNING, "No placeholder match found");
            return false;
        }
        return true;
    }
}
