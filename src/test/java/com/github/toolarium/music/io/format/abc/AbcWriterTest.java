/*
 * AbcWriterTest.java
 *
 * Copyright by toolarium, all rights reserved.
 */
package com.github.toolarium.music.io.format.abc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.toolarium.music.MusicFileFactory;
import com.github.toolarium.music.MusicFileFormat;
import com.github.toolarium.music.TestResourceUtil;
import com.github.toolarium.music.io.SoundingNoteComparator;
import com.github.toolarium.music.model.score.ICreator;
import com.github.toolarium.music.model.score.IScore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;


/**
 * Tests for the ABC notation (.abc) writer: the written tune reads back with the same sounding notes.
 *
 * @author patrick
 */
public class AbcWriterTest {
    private static final Path SAMPLES = TestResourceUtil.getInstance().getSamplesDir();

    /** Closing XML tag shared by all inline MusicXML fragments. */
    private static final String END_MEASURE = "</measure>";

    /**
     * Samples with ties that ABC cannot express: Goldberg ties C sharp to D flat (an enharmonic tie), Reunion ties a
     * note of one voice to a note of another voice. ABC only ties notes of the same pitch in one voice.
     */
    private static final List<String> TIES_NOT_IN_ABC = Arrays.asList("goldberg.mxl", "goldberg.mscz", "Reunion.mxl", "Reunion.mscz");


    /**
     * Tests that the factory returns a writer.
     */
    @Test
    void testFactory() {
        assertNotNull(AbcIOFactory.getInstance().getWriter());
    }


    /**
     * Writes the samples of the text and XML formats as ABC and reads them back: the sounding notes are the same.
     *
     * @throws IOException if the samples cannot be found
     */
    @Test
    void testWriteSamplesAndReadBack() throws IOException {
        List<Path> files = TestResourceUtil.getInstance().findFilesByExtension(".musicxml", ".mxl", ".mei", ".abc", ".ly", ".capx", ".mscz");
        assertTrue(files.size() >= 10, "samples: " + files.size());
        SoundingNoteComparator comparator = SoundingNoteComparator.getInstance();
        List<String> failures = TestResourceUtil.getInstance().processFiles(files, file -> {
            if (TIES_NOT_IN_ABC.contains(file.getFileName().toString())) {
                return null;
            }
            IScore original = MusicFileFactory.getInstance().read(file);
            IScore readBack = MusicFileFactory.getInstance().read(new ByteArrayInputStream(write(original)), MusicFileFormat.ABC);
            assertEquals(original.getParts().size(), readBack.getParts().size(), file.toString());
            return comparator.compare(file.getFileName().toString(), comparator.readConverted(original), comparator.readConverted(readBack));
        });
        assertTrue(failures.isEmpty(), String.join(System.lineSeparator(), failures));
    }


    /**
     * Tests the content of a written tune: header, voices, tuplets, chord symbols and lyrics.
     *
     * @throws IOException if reading or writing fails
     */
    @Test
    void testWriteContent() throws IOException {
        String tuplets = new String(write(MusicFileFactory.getInstance().read(SAMPLES.resolve("lilypond").resolve("tuplets-chords.ly"))),
                StandardCharsets.UTF_8);
        assertTrue(tuplets.startsWith("X:1\nT:Tuplets and Chords\nC:toolarium\nM:4/4\nL:1/8\n"), tuplets);
        assertTrue(tuplets.contains("%%score (S1V1 S1V2)"), tuplets);
        assertTrue(tuplets.contains("(3:2:3\"C\"C E G"), tuplets);
        assertTrue(tuplets.contains("(5:4:5B/2 A/2 G/2 F/2 E/2"), tuplets);
        assertTrue(tuplets.contains("\"G7\"G4"), tuplets);

        String lyrics = new String(write(MusicFileFactory.getInstance().read(SAMPLES.resolve("lilypond").resolve("lyrics.ly"))),
                StandardCharsets.UTF_8);
        assertTrue(lyrics.contains("M:3/4"), lyrics);
        assertTrue(lyrics.contains("w:Sing- ing a tune,"), lyrics);
    }


    /**
     * Tests a tune with transposition, repeats with endings, an arranger and the rights: they survive the round
     * trip.
     *
     * @throws IOException if reading or writing fails
     */
    @Test
    void testWriteRepeatsAndHeader() throws IOException {
        String source = "X:1\nT:Repeats\nC:Composer\nC:arr. Arranger\nN:© 2026 toolarium\nM:4/4\nL:1/4\n"
                + "V:T name=\"Trumpet\" transpose=-2\nK:D\nV:T\n|: d e f g | a4 |1 b4 :|2 c'4 |]\n";
        IScore original = MusicFileFactory.getInstance().read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        String written = new String(write(original), StandardCharsets.UTF_8);
        assertTrue(written.contains("C:arr. Arranger"), written);
        assertTrue(written.contains("N:© 2026 toolarium"), written);
        assertTrue(written.contains("transpose=-2"), written);
        assertTrue(written.contains(":|"), written);
        assertTrue(written.contains("[2"), written);

        IScore readBack = MusicFileFactory.getInstance().read(new ByteArrayInputStream(written.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        SoundingNoteComparator comparator = SoundingNoteComparator.getInstance();
        assertNull(comparator.compare("inline", comparator.readConverted(original), comparator.readConverted(readBack)));
        assertEquals("© 2026 toolarium", readBack.getIdentification().getRights());
        boolean arranger = false;
        for (ICreator creator : readBack.getIdentification().getCreators()) {
            arranger = arranger || "arranger".equals(creator.getType()) && "Arranger".equals(creator.getValue());
        }
        assertTrue(arranger);
    }


    /**
     * Tests that a cross-barline tie survives the ABC round trip: a note tied across a barline must
     * merge back into one sounding note with the combined length.
     *
     * @throws IOException if reading or writing fails
     */
    @Test
    void testCrossBarlineTie() throws IOException {
        // Single voice: c2 d2 e2 A- | A8 (A is tied from last 1/8 of bar 1 to full bar 2)
        String source = "X:1\nT:Tie\nM:4/4\nL:1/8\nK:C\nV:V1\nK:C\nV:V1\nc2 d2 e2 A- | A8 |]\n";
        IScore original = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        String written = new String(write(original), StandardCharsets.UTF_8);
        assertTrue(written.contains("A-"), "tie marker missing in: " + written);
        IScore readBack = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(written.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        SoundingNoteComparator comparator = SoundingNoteComparator.getInstance();
        assertNull(comparator.compare("crossBarlineTie",
                comparator.readConverted(original), comparator.readConverted(readBack)));
    }


    /**
     * Tests that a cross-barline tie from MusicXML survives the ABC round trip: a note split across a
     * barline in MusicXML reads back as one merged sounding note after ABC write and read.
     *
     * @throws IOException if reading or writing fails
     */
    @Test
    void testCrossBarlineTieFromMusicXml() throws IOException {
        // 2/4 measure: C4 half | rest dotted-quarter + A4 eighth tied | A4 half continued
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<score-partwise version=\"4.0\">"
                + "<part-list><score-part id=\"P1\"><part-name>Part</part-name></score-part></part-list>"
                + "<part id=\"P1\">"
                + "<measure number=\"1\">"
                + "<attributes><divisions>4</divisions>"
                + "<time><beats>2</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>"
                + "<note><pitch><step>C</step><octave>5</octave></pitch>"
                + "<duration>8</duration><type>half</type></note>"
                + END_MEASURE
                + "<measure number=\"2\">"
                + "<note><rest/><duration>6</duration><type>quarter</type>"
                + "<dot/></note>"
                + "<note><pitch><step>A</step><octave>4</octave></pitch>"
                + "<duration>2</duration><type>eighth</type>"
                + "<tie type=\"start\"/>"
                + "<notations><tied type=\"start\"/></notations></note>"
                + END_MEASURE
                + "<measure number=\"3\">"
                + "<note><pitch><step>A</step><octave>4</octave></pitch>"
                + "<duration>8</duration><type>half</type>"
                + "<tie type=\"stop\"/>"
                + "<notations><tied type=\"stop\"/></notations></note>"
                + END_MEASURE
                + "</part></score-partwise>";
        IScore original = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.MUSIC_XML);
        String written = new String(write(original), StandardCharsets.UTF_8);
        assertTrue(written.contains("A-"), "tie marker missing in: " + written);
        IScore readBack = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(written.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        SoundingNoteComparator comparator = SoundingNoteComparator.getInstance();
        assertNull(comparator.compare("crossBarlineTieFromMusicXml",
                comparator.readConverted(original), comparator.readConverted(readBack)));
    }


    /**
     * Tests that cross-barline ties with accidentals (sharp, flat) survive the ABC round trip.
     *
     * @throws IOException if reading or writing fails
     */
    @Test
    void testCrossBarlineTieWithAccidentals() throws IOException {
        SoundingNoteComparator comparator = SoundingNoteComparator.getInstance();
        // Sharp: c2 d2 e2 ^A- | ^A2 z6 (A# tied from last 1/8 of bar 1 to first 1/4 of bar 2)
        String sharp = "X:1\nT:Sharp\nM:4/4\nL:1/8\nK:C\nV:V1\nK:C\nV:V1\nc2 d2 e2 ^A- | ^A2 z6 |]\n";
        IScore sharpScore = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(sharp.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        String sharpWritten = new String(write(sharpScore), StandardCharsets.UTF_8);
        IScore sharpReadBack = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(sharpWritten.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        assertNull(comparator.compare("crossBarlineTieSharp",
                comparator.readConverted(sharpScore), comparator.readConverted(sharpReadBack)),
                "sharp round-trip failed; written: " + sharpWritten);

        // Flat: c2 d2 e2 _B- | _B2 z6 (Bb tied from last 1/8 of bar 1 to first 1/4 of bar 2)
        String flat = "X:1\nT:Flat\nM:4/4\nL:1/8\nK:C\nV:V1\nK:C\nV:V1\nc2 d2 e2 _B- | _B2 z6 |]\n";
        IScore flatScore = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(flat.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        String flatWritten = new String(write(flatScore), StandardCharsets.UTF_8);
        IScore flatReadBack = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(flatWritten.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        assertNull(comparator.compare("crossBarlineTieFlat",
                comparator.readConverted(flatScore), comparator.readConverted(flatReadBack)),
                "flat round-trip failed; written: " + flatWritten);

        // Bb spanning full 2/4 measure (matches Il_Mio_Bel_Paradiso pattern)
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<score-partwise version=\"4.0\">"
                + "<part-list><score-part id=\"P1\"><part-name>Part</part-name></score-part></part-list>"
                + "<part id=\"P1\">"
                + "<measure number=\"1\"><attributes><divisions>4</divisions>"
                + "<time><beats>2</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>"
                + "<note><pitch><step>B</step><alter>-1</alter><octave>4</octave></pitch>"
                + "<duration>8</duration><type>half</type>"
                + "<tie type=\"start\"/><notations><tied type=\"start\"/></notations></note>"
                + END_MEASURE
                + "<measure number=\"2\">"
                + "<note><pitch><step>B</step><alter>-1</alter><octave>4</octave></pitch>"
                + "<duration>8</duration><type>half</type>"
                + "<tie type=\"stop\"/><notations><tied type=\"stop\"/></notations></note>"
                + END_MEASURE
                + "</part></score-partwise>";
        IScore bbScore = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.MUSIC_XML);
        String bbWritten = new String(write(bbScore), StandardCharsets.UTF_8);
        IScore bbReadBack = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(bbWritten.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        assertNull(comparator.compare("crossBarlineTieBb",
                comparator.readConverted(bbScore), comparator.readConverted(bbReadBack)),
                "Bb round-trip failed; written: " + bbWritten);
    }


    /**
     * Tests that a multi-part score with a pickup bar round-trips correctly: the pickup advance must be
     * the actual content, not the full measure length, so that all subsequent notes stay in sync.
     *
     * @throws IOException if reading or writing fails
     */
    @Test
    void testPickupBarMultiPart() throws IOException {
        // 3/4 with a 1-beat pickup: Part1 and Part2 both start with a single quarter pickup,
        // then 2 full 3/4 measures.
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<score-partwise version=\"4.0\">"
                + "<part-list>"
                + "<score-part id=\"P1\"><part-name>Part1</part-name></score-part>"
                + "<score-part id=\"P2\"><part-name>Part2</part-name></score-part>"
                + "</part-list>"
                + "<part id=\"P1\">"
                + "<measure number=\"0\" implicit=\"yes\">"
                + "<attributes><divisions>4</divisions>"
                + "<time><beats>3</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>"
                + "<note><pitch><step>C</step><octave>5</octave></pitch>"
                + "<duration>4</duration><type>quarter</type></note>"
                + END_MEASURE
                + "<measure number=\"1\">"
                + "<note><pitch><step>D</step><octave>5</octave></pitch>"
                + "<duration>4</duration><type>quarter</type></note>"
                + "<note><pitch><step>E</step><octave>5</octave></pitch>"
                + "<duration>4</duration><type>quarter</type></note>"
                + "<note><pitch><step>F</step><octave>5</octave></pitch>"
                + "<duration>4</duration><type>quarter</type></note>"
                + END_MEASURE
                + "<measure number=\"2\">"
                + "<note><pitch><step>G</step><octave>5</octave></pitch>"
                + "<duration>12</duration><type>dotted-half</type></note>"
                + END_MEASURE
                + "</part>"
                + "<part id=\"P2\">"
                + "<measure number=\"0\" implicit=\"yes\">"
                + "<attributes><divisions>4</divisions>"
                + "<time><beats>3</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>F</sign><line>4</line></clef></attributes>"
                + "<note><pitch><step>A</step><octave>3</octave></pitch>"
                + "<duration>4</duration><type>quarter</type></note>"
                + END_MEASURE
                + "<measure number=\"1\">"
                + "<note><pitch><step>B</step><octave>3</octave></pitch>"
                + "<duration>12</duration><type>dotted-half</type></note>"
                + END_MEASURE
                + "<measure number=\"2\">"
                + "<note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>12</duration><type>dotted-half</type></note>"
                + END_MEASURE
                + "</part>"
                + "</score-partwise>";
        IScore original = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.MUSIC_XML);
        String written = new String(write(original), StandardCharsets.UTF_8);
        IScore readBack = MusicFileFactory.getInstance().read(
                new ByteArrayInputStream(written.getBytes(StandardCharsets.UTF_8)), MusicFileFormat.ABC);
        assertEquals(original.getParts().size(), readBack.getParts().size());
        SoundingNoteComparator comparator = SoundingNoteComparator.getInstance();
        assertNull(comparator.compare("pickupBarMultiPart",
                comparator.readConverted(original), comparator.readConverted(readBack)),
                "pickup bar round-trip failed; written: " + written);
    }


    /**
     * Writes a score as ABC tune.
     *
     * @param score the score
     * @return the ABC text
     * @throws IOException if writing fails
     */
    private byte[] write(IScore score) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MusicFileFactory.getInstance().write(score, out, MusicFileFormat.ABC);
        return out.toByteArray();
    }
}
