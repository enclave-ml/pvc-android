//! Parses the server-sent events of a streamed chat completion into pieces of text.

use anyhow::{Context, Result, bail, ensure};
use serde_json::Value;

const MAX_LINE_BYTES: usize = 1024 * 1024;

/// A completion stream, fed in chunks that may split lines.
#[derive(Default)]
pub struct Completion {
    pending: String,
    done: bool,
}

impl Completion {
    /// Adds a chunk of the response and returns the text of the lines it completes.
    pub fn push(&mut self, chunk: &str) -> Result<Vec<String>> {
        self.pending.push_str(chunk);
        let mut texts = Vec::new();
        while let Some(end) = self.pending.find('\n') {
            let line: String = self.pending.drain(..=end).collect();
            texts.extend(self.line(&line)?);
        }
        ensure!(
            self.pending.len() <= MAX_LINE_BYTES,
            "a response line is too long"
        );
        Ok(texts)
    }

    /// Ends the response, which must have ended with `[DONE]`, and returns any last text.
    pub fn finish(mut self) -> Result<Vec<String>> {
        let last = std::mem::take(&mut self.pending);
        let text = self.line(&last)?;
        ensure!(self.done, "the response ended without [DONE]");
        Ok(text.into_iter().collect())
    }

    fn line(&mut self, line: &str) -> Result<Option<String>> {
        let line = line.trim();
        if line.is_empty()
            || [":", "event:", "id:", "retry:"]
                .iter()
                .any(|p| line.starts_with(p))
        {
            return Ok(None);
        }
        let data = line.strip_prefix("data:").map_or(line, str::trim_start);
        if data == "[DONE]" {
            self.done = true;
            return Ok(None);
        }
        ensure!(!self.done, "the response continued after [DONE]");
        let event: Value = serde_json::from_str(data).context("invalid completion event")?;
        if let Some(error) = event.get("error").filter(|error| !error.is_null()) {
            bail!("the server returned an error: {error}");
        }
        ensure!(
            event.get("choices").is_some_and(Value::is_array),
            "completion event has no choices"
        );
        match event.pointer("/choices/0/delta/content") {
            None | Some(Value::Null) => Ok(None),
            Some(Value::String(text)) if text.is_empty() => Ok(None),
            Some(Value::String(text)) => Ok(Some(text.clone())),
            Some(_) => bail!("completion content is not text"),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn event(text: &str) -> String {
        format!(
            "data: {}\n\n",
            serde_json::json!({"choices": [{"delta": {"content": text}}]})
        )
    }

    #[test]
    fn yields_text_across_split_chunks() {
        let stream = format!("{}{}data: [DONE]\n", event("hé"), event("llo"));
        let (first, rest) = stream.split_at(20);
        let mut completion = Completion::default();
        let mut texts = completion.push(first).unwrap();
        texts.extend(completion.push(rest).unwrap());
        texts.extend(completion.finish().unwrap());
        assert_eq!(texts, ["hé", "llo"]);
    }

    #[test]
    fn accepts_a_last_line_without_newline() {
        let mut completion = Completion::default();
        assert!(
            completion
                .push(": comment\r\nevent: x\n")
                .unwrap()
                .is_empty()
        );
        completion.push(&event("a")).unwrap();
        completion.push("data: [DONE]").unwrap();
        assert!(completion.finish().unwrap().is_empty());
    }

    #[test]
    fn rejects_errors_and_broken_streams() {
        let mut completion = Completion::default();
        assert!(
            completion
                .push("data: {\"error\":{\"message\":\"failed\"}}\n")
                .is_err()
        );
        assert!(Completion::default().push("data: invalid\n").is_err());
        assert!(
            Completion::default()
                .push("data: {\"choices\":[{\"delta\":{\"content\":1}}]}\n")
                .is_err()
        );

        let mut completion = Completion::default();
        completion.push(&event("a")).unwrap();
        assert!(completion.finish().is_err());

        let mut completion = Completion::default();
        completion.push("data: [DONE]\n").unwrap();
        assert!(completion.push(&event("late")).is_err());
    }
}
