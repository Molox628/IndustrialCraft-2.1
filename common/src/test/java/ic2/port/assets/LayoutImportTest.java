package ic2.port.assets;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

final class LayoutImportTest {
    private static final String FIRST = "assets/ic2/guidef/blast_furnace.xml";

    private static Map<String, byte[]> withPanel(String xml) {
        var inputs = new HashMap<String, byte[]>();
        for (String id : LayoutImport.PANELS) {
            inputs.put("assets/ic2/guidef/" + id + ".xml", "<gui><playerInventory/></gui>".getBytes(UTF_8));
        }
        inputs.put(FIRST, xml.getBytes(UTF_8));
        inputs.put("assets/ic2/guidef/unused.xml", "ignored".getBytes(UTF_8));
        return inputs;
    }

    @Test void gameChildrenMarginsAndGridStepPreserveXmlOrder() throws Exception {
        var inputs = withPanel("""
                <gui width="201">
                  <environment name="other"><slot name="skip"/></environment>
                  <environment name="game">
                    <only><slot style="large" name="a" x="6" y="2" index="3"/></only>
                    <tooltip><slotgrid name="b" style="plain" x="18" offset="2"
                        rows="3" cols="2" spacing="4" vertical="true"/></tooltip>
                    <button event="4" x="7" width="5"/>
                  </environment>
                  <slot name="c"/>
                  <playerInventory x="4" y="10" title="false"/>
                </gui>
                """);
        var result = LayoutImport.convert(Map.copyOf(inputs));
        assertEquals(1, result.size());
        String table = new String(result.get("ic2/guidef.tsv"), UTF_8);
        assertEquals(31, table.lines().filter(line -> line.startsWith("panel\t")).count());
        assertTrue(table.contains("""
                panel\tblast_furnace\t201\t166\t5\t11\tfalse
                slot\ta\tlarge\t11\t7\t3
                slotgrid\tb\tplain\t18\t0\t2\t3\t2\t20\ttrue
                button\t\t\t4\t7\t0\t5\t0
                slot\tc\t\t1\t1\t0
                panel\tblock_cutter\t176\t166\t1\t1\ttrue
                """));
    }

    @Test void missingInputsAndInvalidFieldsAbortTheConversion() {
        assertThrows(IOException.class, () -> LayoutImport.convert(Map.of()));
        for (String xml : new String[]{"<gui/>", "<gui>", "<root><playerInventory/></root>",
                "<gui><playerInventory/><playerInventory/></gui>",
                "<gui><playerInventory/><slot name=\"a&#9;b\"/></gui>",
                "<gui><playerInventory/><slot x=\"?\"/></gui>",
                "<gui><playerInventory title=\"x\"/></gui>",
                "<!DOCTYPE gui [<!ENTITY ref '1'>]><gui><playerInventory x=\"&ref;\"/></gui>"}) {
            assertThrows(IOException.class, () -> LayoutImport.convert(withPanel(xml)), xml);
        }
    }
}
