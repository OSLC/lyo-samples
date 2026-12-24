import java.io.File;
import org.apache.jena.query.Dataset;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.tdb.TDBFactory;

/** Initializes the sample's Jena TDB consumer store from a Turtle file. */
public class InitConsumerStore {
    public static void main(String[] args) {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: InitConsumerStore <tdb-location> <consumer.ttl>");
        }
        Dataset dataset = TDBFactory.createDataset(args[0]);
        Model model = dataset.getDefaultModel();
        RDFDataMgr.read(model, new File(args[1]).toURI().toString());
        dataset.close();
    }
}
