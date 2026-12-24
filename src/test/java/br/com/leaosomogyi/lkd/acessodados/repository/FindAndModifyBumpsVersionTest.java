package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;

import br.com.leaosomogyi.lkd.acessodados.support.MutableClock;
import br.com.leaosomogyi.lkd.acessodados.support.RecordingMongo;

/**
 * O {@code $inc: { version: 1 }} que ninguém escreveu: o código do movimento só cita {@code stock} e {@code updatedAt}, e o
 * Spring Data acrescenta a versão porque a entidade tem {@code @Version}.
 */
class FindAndModifyBumpsVersionTest {

    private static final String ID = "665f1c2e8a1b2c3d4e5f6a7b";

    private final RecordingMongo mongo = new RecordingMongo(new MutableClock());

    @AfterEach
    void close() {
        mongo.close();
    }

    @Test
    void theMovementIsOneAtomicCommand() {
        mongo.modified = new Document("_id", new ObjectId(ID)).append("stock", 7).append("version", 1L);

        assertThat(mongo.repository().applyStockMovement(ID, -3).orElseThrow().getStock()).isEqualTo(7);

        assertThat(mongo.methods()).containsExactly("findOneAndUpdate");
        RecordingMongo.Call call = mongo.call("findOneAndUpdate");
        assertThat(call.document(0)).isEqualTo(new Document("_id", new ObjectId(ID))
                .append("stock", new Document("$gte", 3).append("$lte", 100_003)));
        assertThat(call.document(1)).isEqualTo(new Document("$inc", new Document("stock", -3).append("version", 1L))
                .append("$set", new Document("updatedAt", Date.from(MutableClock.START))));
        assertThat(((FindOneAndUpdateOptions) call.args().get(2)).getReturnDocument()).isEqualTo(ReturnDocument.AFTER);
    }

    @Test
    void nothingMatchedMeansEmpty() {
        assertThat(mongo.repository().applyStockMovement(ID, -3)).isEmpty();
    }
}
