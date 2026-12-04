//! One PVC client and the Tokio runtime it runs on, with blocking methods for the JNI functions.

use crate::completion::Completion;
use anyhow::{Context, Result};
use futures::StreamExt;
use pvc_client_core::{PvcClient, StaticIdToken};
use std::sync::Arc;
use tokio::runtime::{Builder, Runtime};

/// Where the PVC deployment is. The target is reached only through the relay and the gateway.
pub struct Endpoints {
    pub identity_server: String,
    pub ohttp_gateway: String,
    pub relay: String,
    pub target: String,
}

pub struct Client {
    // Declared before the runtime, so it is dropped first.
    pvc: PvcClient,
    runtime: Runtime,
}

impl Client {
    /// Fetches the gateway's OHTTP key. Connects nothing yet.
    pub fn open(endpoints: Endpoints) -> Result<Self> {
        let runtime = Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .context("cannot start the Tokio runtime")?;
        let Endpoints {
            identity_server,
            ohttp_gateway,
            relay,
            target,
        } = endpoints;
        let pvc = runtime
            .block_on(PvcClient::new(
                identity_server,
                ohttp_gateway,
                relay,
                target,
            ))
            .context("cannot get the OHTTP gateway's key")?;
        Ok(Self { pvc, runtime })
    }

    /// Verifies the server's attestation and opens a Noise session.
    /// The client keeps the token to recover the session later.
    pub fn connect(&mut self, id_token: Option<String>) -> Result<()> {
        self.pvc
            .set_id_token_provider(Arc::new(StaticIdToken(id_token.clone())));
        self.runtime
            .block_on(self.pvc.handshake_with_attestation(id_token))
            .context("cannot connect to the PVC server")
    }

    /// Asks the server for fresh evidence bound to `nonce` (64 bytes, base64), verifies it, and
    /// returns its claims as JSON: a list of `[claims, source]` pairs.
    pub fn attest(&mut self, nonce: String) -> Result<String> {
        let claims = self
            .runtime
            .block_on(self.pvc.attest(Some(nonce), None))
            .context("cannot get the server's attestation")?;
        Ok(serde_json::to_string(&claims)?)
    }

    /// Sends an OpenAI-style chat request and passes the answer to `on_text` piece by piece,
    /// until the answer ends or `on_text` returns false.
    pub fn chat(
        &mut self,
        request: &[u8],
        mut on_text: impl FnMut(&str) -> Result<bool>,
    ) -> Result<()> {
        let Self { pvc, runtime } = self;
        runtime.block_on(async {
            let mut stream = pvc.chat_completions(None, request).await?;
            let mut completion = Completion::default();
            while let Some(chunk) = stream.next().await {
                for text in completion.push(&chunk?)? {
                    if !on_text(&text)? {
                        return Ok(());
                    }
                }
            }
            for text in completion.finish()? {
                on_text(&text)?;
            }
            Ok(())
        })
    }
}
