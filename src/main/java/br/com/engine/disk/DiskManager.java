package br.com.engine.disk;
import br.com.engine.record.Record;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;

import br.com.engine.record.RecordStatus;

import java.util.HashMap;

public class DiskManager implements IDiskManager {
	
    static final int HEADER_SIZE = 16;
    static final int COMPACTION_SIZE_THRESHOLD = 1024*1024*4;
    static final int COMPACTION_TOMBSTONE_RATIO_THRESHOLD = 4;
	
	final File file;
	RandomAccessFile raf;
	boolean mapUpToDate = false;
	long activeBytes = 0, inactiveBytes = 0;

	private record Header(long address, int status, long key, int valueSize) {
		long totalSize()   { return HEADER_SIZE + valueSize; }
		long nextAddress() { return address + totalSize(); }
		boolean isActive() { return status == RecordStatus.ACTIVE.getStatus(); }
	}

	@FunctionalInterface
	private interface RecordVisitor {
		void visit(Header header) throws IOException;
	}

	public DiskManager(String folderPath) throws IOException {
		file = new File(folderPath, "data.dat");
		raf = new RandomAccessFile(file, "rw");
		if (raf.length() > 0) {
			compactData();
		}
	}

	@Override
	public Long put(Record record, Long address) throws IOException {
		delete(address);
		raf.seek(raf.length());
	    Long newAddress = raf.getFilePointer();
		Header header = new Header(newAddress, RecordStatus.ACTIVE.getStatus(), record.key(), record.valueSize());
		writeRecord(raf, header, record.value().getBytes(StandardCharsets.UTF_8));
		activeBytes += HEADER_SIZE + record.valueSize();
		return newAddress;
	}

	@Override
	public String get(Long address) throws IOException {
		Header header = readHeader(address);
		if (header == null){
			return null;
		}
		byte[] bytes = new byte[header.valueSize];
		raf.readFully(bytes);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	@Override
	public boolean delete(Long address) throws IOException {
		Header header = readHeader(address);
		if(header != null && header.isActive()) {
			raf.seek(address);
			raf.writeInt(RecordStatus.NOACTIVE.getStatus());
			inactiveBytes += HEADER_SIZE + header.valueSize;
			activeBytes -= HEADER_SIZE + header.valueSize;
			if (inactiveBytes * COMPACTION_TOMBSTONE_RATIO_THRESHOLD >= activeBytes + inactiveBytes
					&& activeBytes + inactiveBytes > COMPACTION_SIZE_THRESHOLD ) { //quando 25% ou mais do arquivo for composto de registros marcados para remoção
				compactData();
			}
			return true;
		}
		return false;
	}

    private Header readHeader(Long address) throws IOException{
		int status, valueSize;
		long key;
		if (address == null || address < 0 || address + HEADER_SIZE > raf.length()){
			return null;
		}
		raf.seek(address);
		status = raf.readInt();
		key = raf.readLong();
		valueSize = raf.readInt();
		if (address + HEADER_SIZE + valueSize> raf.length()){
			return null;
		}
		return new Header(address, status, key, valueSize);
	}

	private void scan(RecordVisitor visitor) throws IOException{
		long address = 0L;
		Header header;
		while((header = readHeader(address)) != null) {
			visitor.visit(header);
			address = header.nextAddress();
		}
	}

	@Override
	public Map<Long, Long> getActiveRecords() throws IOException  {
		Map<Long, Long> map = new HashMap<>();
		scan(header -> {
			if(header.isActive()){
				map.put(header.key, header.address);
			}
		});
		mapUpToDate = true;
		return map;
	}

	public boolean getMapUpdateStatus() {
		return mapUpToDate;
	}

	private void copyRecordToFile(Header header, RandomAccessFile output) throws IOException {
		byte[] recordData = new byte[header.valueSize];
		raf.seek(header.address + HEADER_SIZE);
		raf.readFully(recordData);
		writeRecord(output, header, recordData);
	}

	private void compactData() throws IOException {
		File tempFile = new File(file.getParent(), "dataTemp.dat");
		try (RandomAccessFile tempRAF = new RandomAccessFile(tempFile, "rw")) {
			tempRAF.setLength(0);
			scan(header -> {
				if (header.isActive()){
					copyRecordToFile(header, tempRAF);
				}
			});
			tempRAF.getFD().sync();
		}
		raf.close();
		try {
			Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			tempFile.delete();
			raf = new RandomAccessFile(file, "rw");
		}
		mapUpToDate = false;
		calculateActiveRecordsSize();
		}

	private void calculateActiveRecordsSize() throws IOException {
		activeBytes = 0;
		inactiveBytes = 0;
		scan(header -> {
			if (header.isActive()) {
				activeBytes += HEADER_SIZE + header.valueSize;
			} else {
				inactiveBytes += HEADER_SIZE + header.valueSize;
			}
		});
	}
	private void writeRecord(RandomAccessFile output, Header header, byte[] recordData) throws IOException {
		output.writeInt(header.status());
		output.writeLong(header.key());
		output.writeInt(header.valueSize());
		output.write(recordData);
	}
	public void close() throws IOException {
		raf.close();
	}
}
