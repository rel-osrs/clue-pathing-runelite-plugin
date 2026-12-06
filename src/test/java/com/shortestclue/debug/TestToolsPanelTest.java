package com.shortestclue.debug;

import static org.junit.Assert.assertNotNull;
import java.util.List;
import com.shortestclue.ShortestCluePlugin;
import org.junit.Test;

/**
 * Test tools only (src/test, see docs/TESTING.md): every test case row finds a clue in the picker's list.
 */
public class TestToolsPanelTest
{
	@Test
	public void everyCaseFindsItsClue()
	{
		List<CluePickerPanel.ClueEntry> entries = ClueDebugInfo.buildClueEntries(null, new ShortestCluePlugin()::computeDestinations);
		for (TestToolsPanel.Case testCase : TestToolsPanel.CASES)
		{
			if (testCase.search == null)
			{
				continue;
			}
			CluePickerPanel.ClueEntry entry = TestToolsPanel.find(entries, testCase.search);
			System.out.println(testCase + "  ->  " + (entry == null ? "NOT FOUND" : entry.getType() + ": " + entry.getLabel()));
			assertNotNull(testCase.toString(), entry);
		}
	}
}
