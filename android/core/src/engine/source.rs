// SPDX-License-Identifier: GPL-3.0-only
use std::io::{Cursor, Read, Seek, SeekFrom};

pub trait ReadSeek: Read + Seek + Send {}

impl<T: Read + Seek + Send> ReadSeek for T {}

pub struct MemorySource {
    cursor: Cursor<Vec<u8>>,
}

impl MemorySource {
    pub fn new(data: Vec<u8>) -> Self {
        Self { cursor: Cursor::new(data) }
    }

    pub fn len(&self) -> u64 {
        self.cursor.get_ref().len() as u64
    }

    pub fn is_empty(&self) -> bool {
        self.cursor.get_ref().is_empty()
    }

    pub fn position(&self) -> u64 {
        self.cursor.position()
    }
}

impl Read for MemorySource {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        self.cursor.read(buf)
    }
}

impl Seek for MemorySource {
    fn seek(&mut self, pos: SeekFrom) -> std::io::Result<u64> {
        self.cursor.seek(pos)
    }

    fn rewind(&mut self) -> std::io::Result<()> {
        self.cursor.rewind()
    }

    fn stream_position(&mut self) -> std::io::Result<u64> {
        self.cursor.stream_position()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn memory_source_supports_real_read_and_seek() {
        let mut source = MemorySource::new(b"0123456789".to_vec());
        let mut first = [0u8; 4];
        assert_eq!(source.read(&mut first).unwrap(), 4);
        assert_eq!(&first, b"0123");
        assert_eq!(source.seek(SeekFrom::Start(7)).unwrap(), 7);
        let mut tail = [0u8; 3];
        assert_eq!(source.read(&mut tail).unwrap(), 3);
        assert_eq!(&tail, b"789");
        assert_eq!(source.seek(SeekFrom::End(-2)).unwrap(), 8);
        assert_eq!(source.position(), 8);
    }
}
