using System;
using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.RegularExpressions;

/// Extracts text strings from a ReportLab PDF (ASCII85 + Flate content streams), one string per line.
public static class PdfText
{
    static byte[] Ascii85(string t)
    {
        var o = new MemoryStream();
        var clean = new StringBuilder();
        foreach (char ch in t) if (!char.IsWhiteSpace(ch)) clean.Append(ch);
        t = clean.ToString();
        if (t.EndsWith("~>")) t = t.Substring(0, t.Length - 2);
        int i = 0, n = t.Length;
        while (i < n)
        {
            if (t[i] == 'z') { o.Write(new byte[4], 0, 4); i++; continue; }
            int c = Math.Min(5, n - i);
            uint v = 0;
            for (int k = 0; k < 5; k++)
            {
                int d = k < c ? t[i + k] - 33 : 84;
                v = unchecked(v * 85 + (uint)d);
            }
            byte[] b = { (byte)(v >> 24), (byte)(v >> 16), (byte)(v >> 8), (byte)v };
            o.Write(b, 0, c - 1);
            i += c;
        }
        return o.ToArray();
    }

    static string Unescape(string s)
    {
        var sb = new StringBuilder();
        for (int i = 0; i < s.Length; i++)
        {
            if (s[i] == '\\' && i + 1 < s.Length)
            {
                i++;
                char c = s[i];
                if (char.IsDigit(c))
                {
                    int j = i, val = 0, cnt = 0;
                    while (j < s.Length && cnt < 3 && char.IsDigit(s[j])) { val = val * 8 + (s[j] - '0'); j++; cnt++; }
                    sb.Append((char)val);
                    i = j - 1;
                }
                else sb.Append(c);
            }
            else sb.Append(s[i]);
        }
        return sb.ToString();
    }

    /// One entry per page; each entry is the page's text strings joined by newlines.
    public static string[] Pages(string path)
    {
        string s = Encoding.GetEncoding(28591).GetString(File.ReadAllBytes(path));
        var pages = new System.Collections.Generic.List<string>();
        foreach (Match m in Regex.Matches(s, "stream\r?\n(.*?)endstream", RegexOptions.Singleline))
        {
            byte[] raw = Ascii85(m.Groups[1].Value);
            string txt;
            try
            {
                using (var ms = new MemoryStream(raw, 2, raw.Length - 2))
                using (var ds = new DeflateStream(ms, CompressionMode.Decompress))
                using (var r = new StreamReader(ds, Encoding.GetEncoding(28591)))
                    txt = r.ReadToEnd();
            }
            catch { continue; }
            if (!txt.Contains("BT")) continue;
            // Each BT..ET block (a table cell or paragraph) starts with a marker line "§ x y" from the
            // last "cm" translation, followed by its text lines.
            var sb = new StringBuilder();
            string x = "0", y = "0";
            var tok = new Regex(@"(-?[\d.]+) -?[\d.]+ -?[\d.]+ -?[\d.]+ (-?[\d.]+) (-?[\d.]+) cm|\bBT\b|\(((?:\\.|[^\\)])*)\)");
            foreach (Match t in tok.Matches(txt))
            {
                if (t.Value.EndsWith(" cm")) { x = t.Groups[2].Value; y = t.Groups[3].Value; }
                else if (t.Value == "BT") sb.Append("§ ").Append(x).Append(' ').Append(y).Append('\n');
                else sb.Append(Unescape(t.Groups[4].Value)).Append('\n');
            }
            pages.Add(sb.ToString());
        }
        return pages.ToArray();
    }
}
