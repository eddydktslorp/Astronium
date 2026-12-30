//! Wire types for the versioned Astronium LAN protocol.
//!
//! The JSON shapes here mirror `protocol/v1/*.schema.json`.

use serde::{Deserialize, Serialize};
use serde_json::Value;

pub mod backup;
pub use backup::*;
pub mod backup_crypto;
pub use backup_crypto::*;

pub const PROTOCOL_VERSION: i32 = 1;

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct Stamp {
    pub wall_ms: i64,
    pub counter: i64,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct Operation {
    pub v: i32,
    pub op_id: String,
    pub device_id: String,
    pub stamp: Stamp,
    pub kind: String,
    pub payload: Value,
}

impl Operation {
    pub fn new(
        op_id: impl Into<String>,
        device_id: impl Into<String>,
        stamp: Stamp,
        kind: impl Into<String>,
        payload: Value,
    ) -> Self {
        Self {
            v: PROTOCOL_VERSION,
            op_id: op_id.into(),
            device_id: device_id.into(),
            stamp,
            kind: kind.into(),
            payload,
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct SyncRequest {
    pub v: i32,
    #[serde(rename = "type")]
    pub message_type: String,
    pub device_id: String,
    pub cursor: Option<String>,
    pub operations: Vec<Operation>,
}

impl SyncRequest {
    pub fn new(
        device_id: impl Into<String>,
        cursor: Option<String>,
        operations: Vec<Operation>,
    ) -> Self {
        Self {
            v: PROTOCOL_VERSION,
            message_type: "request".into(),
            device_id: device_id.into(),
            cursor,
            operations,
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct SyncResponse {
    pub v: i32,
    #[serde(rename = "type")]
    pub message_type: String,
    pub device_id: String,
    pub cursor: String,
    pub ack: Vec<String>,
    pub operations: Vec<Operation>,
    pub full_snapshot_required: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct PairRequest {
    pub code: String,
    #[serde(default)]
    pub device_id: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct PairResponse {
    pub token: String,
    pub server_id: String,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn examples_round_trip_through_the_wire_types() {
        let examples: Value =
            serde_json::from_str(include_str!("../../../../protocol/v1/examples.json")).unwrap();
        let operations: Vec<Operation> =
            serde_json::from_value(examples["operations"].clone()).unwrap();
        assert_eq!(operations.len(), 3);
        assert_eq!(operations[0].kind, "log.add");
        assert_eq!(operations[1].kind, "diary.set");
        assert_eq!(operations[2].kind, "habit.upsert");

        let request: SyncRequest =
            serde_json::from_value(examples["request"].clone()).unwrap();
        assert_eq!(request.message_type, "request");
        assert!(request.cursor.is_none());
        let response: SyncResponse =
            serde_json::from_value(examples["response"].clone()).unwrap();
        assert_eq!(response.message_type, "response");
        assert_eq!(response.ack.len(), 1);

        let encoded = serde_json::to_value(&operations[0]).unwrap();
        assert_eq!(encoded["v"], 1);
        assert_eq!(encoded["stamp"]["counter"], 0);
    }

    #[test]
    fn operation_constructor_sets_the_protocol_version() {
        let op = Operation::new(
            "op-test",
            "device-a",
            Stamp { wall_ms: 10, counter: 2 },
            "log.add",
            serde_json::json!({"habit_id": "h", "date": "2026-12-30", "delta": 1}),
        );
        assert_eq!(op.v, PROTOCOL_VERSION);
        assert!(serde_json::to_string(&op).unwrap().contains("\"kind\":\"log.add\""));
    }
}
